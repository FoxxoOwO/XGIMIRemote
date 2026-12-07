package com.teres4.xgimiremote.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.teres4.xgimiremote.ble.BleWakeState
import com.teres4.xgimiremote.ble.XgimiBleWakeManager
import com.teres4.xgimiremote.data.ProjectorSettingsRepository
import com.teres4.xgimiremote.gtv.GtvTlsCredentials
import com.teres4.xgimiremote.model.BleWakeStatus
import com.teres4.xgimiremote.model.ConnectionState
import com.teres4.xgimiremote.model.DiscoveredDevice
import com.teres4.xgimiremote.model.GtvPairingState
import com.teres4.xgimiremote.model.GtvStatus
import com.teres4.xgimiremote.model.PowerState
import com.teres4.xgimiremote.model.XgimiCommand
import com.teres4.xgimiremote.model.XgimiRemoteUiState
import com.teres4.xgimiremote.network.GoogleTvNsdDiscovery
import com.teres4.xgimiremote.network.GoogleTvPairingClient
import com.teres4.xgimiremote.network.GoogleTvRemoteClient
import com.teres4.xgimiremote.network.XgimiDiscoveryManager
import com.teres4.xgimiremote.network.XgimiUdpClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class XgimiRemoteViewModel(
    application: Application,
    private val repository: ProjectorSettingsRepository = ProjectorSettingsRepository(application),
    private val udpClient: XgimiUdpClient = XgimiUdpClient(application),
    private val bleWakeManager: XgimiBleWakeManager = XgimiBleWakeManager(application),
    private val discoveryManager: XgimiDiscoveryManager = XgimiDiscoveryManager(),
    private val gtvCredentials: GtvTlsCredentials = GtvTlsCredentials(application),
    private val gtvRemoteClient: GoogleTvRemoteClient = GoogleTvRemoteClient(gtvCredentials),
    private val gtvPairingClient: GoogleTvPairingClient = GoogleTvPairingClient(gtvCredentials),
    private val gtvDiscovery: GoogleTvNsdDiscovery = GoogleTvNsdDiscovery(application),
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(XgimiRemoteUiState())
    val uiState: StateFlow<XgimiRemoteUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var probeJob: Job? = null
    private var bleJob: Job? = null
    private var pairingJob: Job? = null
    private var pendingPairingCode: CompletableDeferred<String?>? = null
    private var autoDiscoveryDone = false

    init {
        // Observe saved settings
        viewModelScope.launch {
            repository.settingsFlow.collect { settings ->
                _uiState.update { currentState ->
                    currentState.copy(
                        currentIp = settings.ip,
                        currentMac = settings.mac,
                        bleTokenHex = settings.bleTokenHex,
                        autoConnect = settings.autoConnect,
                        udpPort = settings.port,
                        gtvPaired = settings.gtvPaired,
                        gtvName = settings.gtvName,
                        preferAdb = settings.preferAdb,
                    )
                }
                // Auto probe if autoConnect is enabled and IP is set
                if (settings.autoConnect && settings.ip.isNotBlank()) {
                    probePowerState()
                }
                // No saved projector yet – find it instead of asking the user for an IP.
                if (!autoDiscoveryDone && settings.ip.isBlank()) {
                    autoDiscoveryDone = true
                    discoverGoogleTvs()
                }
            }
        }

        // Observe BLE wake state
        viewModelScope.launch {
            bleWakeManager.wakeState.collect { wakeState ->
                when (wakeState) {
                    is BleWakeState.Idle -> {
                        _uiState.update { it.copy(bleWakeStatus = BleWakeStatus.IDLE, bleWakeRemainingMs = 0L) }
                    }
                    is BleWakeState.Advertising -> {
                        _uiState.update {
                            it.copy(
                                bleWakeStatus = BleWakeStatus.ADVERTISING,
                                bleWakeRemainingMs = wakeState.remainingMs,
                                feedbackMessage = "Broadcasting BLE wake signal... (${(wakeState.remainingMs / 1000) + 1}s)",
                            )
                        }
                    }
                    is BleWakeState.Success -> {
                        _uiState.update {
                            it.copy(
                                bleWakeStatus = BleWakeStatus.SUCCESS,
                                bleWakeRemainingMs = 0L,
                                feedbackMessage = "BLE Wake signal sent successfully! Probing projector status...",
                            )
                        }
                        // Probe device power state after sending wake signal
                        probePowerState()
                    }
                    is BleWakeState.Error -> {
                        _uiState.update {
                            it.copy(
                                bleWakeStatus = BleWakeStatus.ERROR,
                                bleWakeRemainingMs = 0L,
                                feedbackMessage = "BLE Wake Error: ${wakeState.message}",
                            )
                        }
                    }
                }
            }
        }
        // Observe Google TV remote service state
        viewModelScope.launch {
            gtvRemoteClient.state.collect { gtv ->
                _uiState.update {
                    it.copy(
                        gtvStatus = gtv.status,
                        gtvDeviceName = gtv.deviceName ?: it.gtvDeviceName,
                        gtvIsOn = gtv.isOn ?: it.gtvIsOn,
                    )
                }
            }
        }
    }

    /**
     * Triggers BLE Power On broadcast signal.
     */
    fun sendPowerOnBle() {
        val currentToken = uiState.value.bleTokenHex
        if (currentToken.isBlank()) {
            _uiState.update { it.copy(feedbackMessage = "BLE Token is empty. Please set a valid hex token in settings.") }
            return
        }

        bleJob?.cancel()
        bleJob = viewModelScope.launch {
            val result = bleWakeManager.sendPowerOnBleSignal(currentToken)
            if (result.isFailure) {
                val err = result.exceptionOrNull()?.message ?: "Failed to broadcast BLE Wake signal."
                _uiState.update {
                    it.copy(
                        bleWakeStatus = BleWakeStatus.ERROR,
                        feedbackMessage = err,
                    )
                }
            }
        }
    }

    /**
     * Sends a remote control command. Prefers the official Google TV remote service
     * (TLS key injection) and falls back to ADB / UDP when it is not paired or silent.
     */
    fun sendCommand(command: XgimiCommand) {
        val ip = uiState.value.currentIp
        val port = uiState.value.udpPort

        if (ip.isBlank()) {
            _uiState.update {
                it.copy(feedbackMessage = "Není nastavena IP adresa projektoru. Vyhledejte zařízení v síti.")
            }
            return
        }

        viewModelScope.launch {
            val keyCode = command.keyCode
            val gtvResult = if (!uiState.value.preferAdb && uiState.value.gtvPaired && keyCode != null) {
                gtvRemoteClient.sendKey(ip, keyCode)
            } else {
                null
            }

            if (gtvResult?.isSuccess == true) {
                _uiState.update {
                    it.copy(
                        lastCommandSent = command.displayName,
                        feedbackMessage = null,
                        connectionState = ConnectionState.CONNECTED,
                    )
                }
                if (command == XgimiCommand.POWER_OFF) {
                    _uiState.update {
                        it.copy(powerState = PowerState.OFF, gtvIsOn = false)
                    }
                }
                return@launch
            }

            val result = udpClient.sendCommand(ip, command, port)

            _uiState.update { currentState ->
                if (result.isSuccess) {
                    currentState.copy(
                        lastCommandSent = command.displayName,
                        feedbackMessage = null,
                    )
                } else {
                    currentState.copy(
                        feedbackMessage = "Chyba při odesílání ${command.displayName}: ${result.exceptionOrNull()?.message}",
                    )
                }
            }

            if (command == XgimiCommand.POWER_OFF && result.isSuccess) {
                _uiState.update {
                    it.copy(
                        powerState = PowerState.OFF,
                        connectionState = ConnectionState.DISCONNECTED,
                    )
                }
            }
        }
    }

    /**
     * Starts the one-time certificate pairing with the Google TV remote service.
     * The TV then shows a 6-symbol code which must be entered via
     * [submitGoogleTvPairingCode].
     */
    fun startGoogleTvPairing(host: String? = null) {
        val knownIp = host ?: uiState.value.currentIp
        pairingJob?.cancel()
        gtvPairingClient.cancel()
        val codeSlot = CompletableDeferred<String?>()
        pendingPairingCode = codeSlot
        _uiState.update {
            it.copy(
                gtvPairingState = GtvPairingState.STARTING,
                gtvPairingError = null,
                feedbackMessage = if (host == null) "Hledám projektor v síti…" else null,
            )
        }

        pairingJob = viewModelScope.launch {
            // Discovering first means a stale saved IP can never mask the projector.
            val discovered = if (host == null) findProjectors() else emptyList()
            val ip = host ?: discovered.firstOrNull()?.ip ?: knownIp
            if (ip.isBlank()) {
                pendingPairingCode = null
                _uiState.update {
                    it.copy(
                        gtvPairingState = GtvPairingState.ERROR,
                        gtvPairingError = "Projektor nenalezen",
                        feedbackMessage = "Projektor nenalezen – zkontrolujte, že je zapnutý a ve stejné Wi-Fi.",
                    )
                }
                return@launch
            }
            if (ip != knownIp) repository.updateIp(ip)
            val result = gtvPairingClient.pair(ip, clientName = "XGIMI Remote") {
                _uiState.update { it.copy(gtvPairingState = GtvPairingState.AWAITING_CODE) }
                codeSlot.await()
            }
            pendingPairingCode = null
            val outcome = result.getOrNull()
            if (outcome != null) {
                repository.updateGtvPairing(true, outcome.serverName.orEmpty())
                _uiState.update {
                    it.copy(
                        gtvPaired = true,
                        gtvName = outcome.serverName.orEmpty(),
                        gtvPairingState = GtvPairingState.SUCCESS,
                        gtvPairingError = null,
                        feedbackMessage = "Google TV spárována – ovládání přes Remote API je aktivní.",
                    )
                }
                probePowerState()
            } else {
                val message = result.exceptionOrNull()?.message ?: "Párování selhalo"
                _uiState.update {
                    it.copy(
                        gtvPairingState = GtvPairingState.ERROR,
                        gtvPairingError = message,
                        feedbackMessage = message,
                    )
                }
            }
        }
    }

    /** Submits the 6-symbol code displayed by the TV and finishes pairing. */
    fun submitGoogleTvPairingCode(code: String) {
        val slot = pendingPairingCode
        if (slot == null || _uiState.value.gtvPairingState != GtvPairingState.AWAITING_CODE) {
            _uiState.update { it.copy(gtvPairingError = "Párování neběží – spusťte jej znovu.") }
            return
        }
        slot.complete(code.trim())
    }

    /** Aborts a running pairing attempt. */
    fun cancelGoogleTvPairing() {
        pendingPairingCode?.complete(null)
        pendingPairingCode = null
        pairingJob?.cancel()
        gtvPairingClient.cancel()
        _uiState.update {
            it.copy(gtvPairingState = GtvPairingState.IDLE, gtvPairingError = null)
        }
    }

    /** Deletes the stored certificate so the TV has to be paired again. */
    fun forgetGoogleTvPairing() {
        gtvRemoteClient.disconnect()
        gtvCredentials.forget()
        viewModelScope.launch {
            repository.updateGtvPairing(false)
            _uiState.update {
                it.copy(
                    gtvPaired = false,
                    gtvName = "",
                    gtvPairingState = GtvPairingState.IDLE,
                    gtvPairingError = null,
                    gtvStatus = GtvStatus.IDLE,
                    feedbackMessage = "Párování s Google TV bylo odstraněno.",
                )
            }
        }
    }

    fun setPreferAdb(preferAdb: Boolean) {
        _uiState.update { it.copy(preferAdb = preferAdb) }
        viewModelScope.launch { repository.updatePreferAdb(preferAdb) }
    }

    /**
     * mDNS first (same way the Google TV app finds devices), then a subnet scan narrowed to hosts
     * exposing the remote port – so discovery works even when the projector does not advertise mDNS.
     */
    private suspend fun findProjectors(): List<DiscoveredDevice> {
        _uiState.update { it.copy(isScanning = true, scanProgress = 0f) }
        val mdns = gtvDiscovery.discover()
        val devices = if (mdns.isNotEmpty()) {
            mdns
        } else {
            discoveryManager.scanSubnet(getApplication()) { scanned, total ->
                _uiState.update { it.copy(scanProgress = scanned.toFloat() / total) }
            }
                .filter { GoogleTvNsdDiscovery.REMOTE_PORT in it.openPorts }
                .map { it.copy(isLikelyXgimi = true, deviceName = "Google TV (${it.ip})") }
        }
        _uiState.update { it.copy(isScanning = false, scanProgress = 1f, discoveredDevices = devices) }
        return devices
    }

    /**
     * Finds Google TV devices so the user does not have to type an IP address.
     */
    fun discoverGoogleTvs() {
        scanJob?.cancel()
        _uiState.update {
            it.copy(
                isScanning = true,
                scanProgress = 0f,
                feedbackMessage = "Hledám projektor v síti…",
            )
        }

        scanJob = viewModelScope.launch {
            val devices = findProjectors()

            _uiState.update { state ->
                val only = devices.singleOrNull()
                state.copy(
                    currentIp = only?.ip ?: state.currentIp,
                    feedbackMessage = when {
                        only != null -> "Nalezeno: ${only.deviceName} (${only.ip})"
                        devices.isNotEmpty() -> "Nalezeno ${devices.size} zařízení"
                        else -> "Nic nenalezeno – zkontrolujte, že je projektor zapnutý a ve stejné síti"
                    },
                )
            }
        }
    }

    /**
     * Scans local Wi-Fi subnet for active XGIMI projectors.
     */
    fun scanForDevices() {
        scanJob?.cancel()
        _uiState.update {
            it.copy(
                isScanning = true,
                scanProgress = 0f,
                connectionState = ConnectionState.DISCOVERING,
                feedbackMessage = "Scanning local Wi-Fi network for XGIMI projectors...",
            )
        }

        scanJob = viewModelScope.launch {
            val devices = discoveryManager.scanSubnet(
                context = getApplication(),
            ) { scanned, total ->
                val progress = scanned.toFloat() / total.toFloat()
                _uiState.update { it.copy(scanProgress = progress) }
            }

            _uiState.update { currentState ->
                val newConnState = if (currentState.currentIp.isNotBlank() && (currentState.powerState == PowerState.ON)) {
                    ConnectionState.CONNECTED
                } else {
                    ConnectionState.DISCONNECTED
                }

                currentState.copy(
                    discoveredDevices = devices,
                    isScanning = false,
                    scanProgress = 1f,
                    connectionState = newConnState,
                    feedbackMessage = if (devices.isEmpty()) {
                        "Scan complete. No active XGIMI projectors found on local network."
                    } else {
                        "Scan complete. Found ${devices.size} device(s)."
                    },
                )
            }
        }
    }

    /**
     * Probes current projector IP address to check online/power state.
     */
    fun probePowerState() {
        val ip = uiState.value.currentIp
        if (ip.isBlank()) {
            _uiState.update {
                it.copy(
                    powerState = PowerState.UNKNOWN,
                    connectionState = ConnectionState.DISCONNECTED,
                )
            }
            return
        }

        probeJob?.cancel()
        _uiState.update { it.copy(connectionState = ConnectionState.CONNECTING) }

        probeJob = viewModelScope.launch {
            val probeResult = discoveryManager.probeDevice(ip)
            if (probeResult.isOnline && uiState.value.gtvPaired && !uiState.value.preferAdb) {
                // The remote service handshake reports the real power state, which is
                // more reliable than an open TCP port alone.
                val gtvPower = gtvRemoteClient.probePower(ip).getOrNull()
                if (gtvPower != null) {
                    _uiState.update { currentState ->
                        currentState.copy(
                            powerState = if (gtvPower) PowerState.ON else PowerState.OFF,
                            connectionState = ConnectionState.CONNECTED,
                            gtvIsOn = gtvPower,
                            openPorts = probeResult.openPorts,
                        )
                    }
                    return@launch
                }
            }
            _uiState.update { currentState ->
                if (probeResult.isOnline) {
                    val portsFormatted = if (probeResult.openPorts.isNotEmpty()) {
                        probeResult.openPorts.joinToString(", ")
                    } else {
                        "píng OK"
                    }
                    val adbHint = if (probeResult.openPorts.contains(5555)) {
                        "\n(Port 5555 otevřen. Pokud se na obrazovce projektoru zobrazí okno 'Povolit ladění ADB?', zvolte 'Povolit'.)"
                    } else ""
                    currentState.copy(
                        powerState = PowerState.ON,
                        connectionState = ConnectionState.CONNECTED,
                        openPorts = probeResult.openPorts,
                        feedbackMessage = "Projektor $ip je ONLINE (porty: $portsFormatted).$adbHint",
                    )
                } else {
                    currentState.copy(
                        powerState = PowerState.OFF,
                        connectionState = ConnectionState.DISCONNECTED,
                        openPorts = emptyList(),
                        feedbackMessage = "Projektor $ip je OFFLINE nebo nedostupný.",
                    )
                }
            }
        }
    }

    /**
     * Selects a discovered device from the scan list and sets its IP.
     */
    fun selectDiscoveredDevice(device: DiscoveredDevice) {
        viewModelScope.launch {
            repository.updateIp(device.ip)
            _uiState.update {
                it.copy(
                    currentIp = device.ip,
                    feedbackMessage = "Selected device: ${device.deviceName}",
                )
            }
            probePowerState()
        }
    }

    /**
     * Saves user configuration settings.
     */
    fun saveSettings(
        ip: String,
        mac: String,
        bleTokenHex: String,
        autoConnect: Boolean,
        port: Int = 16788,
    ) {
        viewModelScope.launch {
            repository.updateSettings(ip, mac, bleTokenHex, autoConnect, port)
            _uiState.update {
                it.copy(
                    currentIp = ip.trim(),
                    currentMac = mac.trim(),
                    bleTokenHex = bleTokenHex.trim(),
                    autoConnect = autoConnect,
                    udpPort = port,
                    feedbackMessage = "Settings saved successfully.",
                )
            }
            probePowerState()
        }
    }

    /**
     * Clears current feedback message.
     */
    fun clearFeedbackMessage() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        gtvRemoteClient.close()
        gtvPairingClient.cancel()
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(XgimiRemoteViewModel::class.java)) {
                return XgimiRemoteViewModel(application) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
