package com.teres4.xgimiremote.model

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DISCOVERING
}

enum class PowerState {
    ON,
    OFF,
    UNKNOWN
}

enum class BleWakeStatus {
    IDLE,
    ADVERTISING,
    SUCCESS,
    ERROR
}

data class XgimiRemoteUiState(
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val powerState: PowerState = PowerState.UNKNOWN,
    val currentIp: String = "",
    val currentMac: String = "",
    val bleTokenHex: String = "51f55a6d78e450ffffff0000000b000d",
    val autoConnect: Boolean = true,
    val udpPort: Int = 16788,
    val bleWakeStatus: BleWakeStatus = BleWakeStatus.IDLE,
    val bleWakeRemainingMs: Long = 0L,
    val feedbackMessage: String? = null,
    val discoveredDevices: List<DiscoveredDevice> = emptyList(),
    val isScanning: Boolean = false,
    val scanProgress: Float = 0f,
    val lastCommandSent: String? = null,
    val openPorts: List<Int> = emptyList(),
    val gtvPaired: Boolean = false,
    val gtvName: String = "",
    /** true = control over ADB/UDP, false = Google TV Remote API (default). */
    val preferAdb: Boolean = false,
    val gtvStatus: GtvStatus = GtvStatus.IDLE,
    val gtvDeviceName: String? = null,
    val gtvIsOn: Boolean? = null,
    val gtvPairingState: GtvPairingState = GtvPairingState.IDLE,
    val gtvPairingError: String? = null,
)
