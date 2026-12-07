package com.teres4.xgimiremote.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.PermDeviceInformation
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.teres4.xgimiremote.data.ProjectorSettings
import com.teres4.xgimiremote.model.DiscoveredDevice
import com.teres4.xgimiremote.model.GtvPairingState
import com.teres4.xgimiremote.model.XgimiRemoteUiState
import com.teres4.xgimiremote.ui.theme.XGIMIRemoteTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XgimiSettingsScreen(
    uiState: XgimiRemoteUiState,
    onNavigateBack: () -> Unit,
    onScanForDevices: () -> Unit,
    onSelectDevice: (DiscoveredDevice) -> Unit,
    onSaveSettings: (ip: String, mac: String, bleTokenHex: String, autoConnect: Boolean, port: Int) -> Unit,
    onStartGoogleTvPairing: () -> Unit,
    onStartGoogleTvPairingAt: (String) -> Unit,
    onDiscoverGoogleTvs: () -> Unit,
    onSubmitGoogleTvPairingCode: (String) -> Unit,
    onCancelGoogleTvPairing: () -> Unit,
    onForgetGoogleTvPairing: () -> Unit,
    onPreferAdbChange: (Boolean) -> Unit,
    onClearFeedback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var ipText by remember(uiState.currentIp) { mutableStateOf(uiState.currentIp) }
    var macText by remember(uiState.currentMac) { mutableStateOf(uiState.currentMac) }
    var bleTokenText by remember(uiState.bleTokenHex) { mutableStateOf(uiState.bleTokenHex) }
    var autoConnectState by remember(uiState.autoConnect) { mutableStateOf(uiState.autoConnect) }
    var portText by remember(uiState.udpPort) { mutableStateOf(uiState.udpPort.toString()) }
    var pairingCodeText by remember { mutableStateOf("") }

    LaunchedEffect(uiState.feedbackMessage) {
        uiState.feedbackMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            onClearFeedback()
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = "Nastavení projektoru",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Zpět",
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 1. Local Network Scanner Card ("Automatické vyhledávání v síti")
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WifiFind,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Automatické vyhledávání v síti",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Text(
                        text = "Vyhledejte aktivní projektory XGIMI připojené ke stejné Wi-Fi síti.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = onScanForDevices,
                        enabled = !uiState.isScanning,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (uiState.isScanning) "Skenování..." else "Skenovat síť")
                    }

                    if (uiState.isScanning) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            LinearProgressIndicator(
                                progress = { uiState.scanProgress },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Probíhá skenování místní sítě...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // Discovered devices list
                    if (uiState.discoveredDevices.isNotEmpty()) {
                        Text(
                            text = "Nalezená zařízení (${uiState.discoveredDevices.size}):",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 4.dp)
                        )

                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            uiState.discoveredDevices.forEach { device ->
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = device.ip,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                if (device.isLikelyXgimi) {
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.primaryContainer,
                                                        shape = RoundedCornerShape(6.dp)
                                                    ) {
                                                        Text(
                                                            text = "XGIMI",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            val portsFormatted = if (device.openPorts.isNotEmpty()) {
                                                val portsList = device.openPorts.joinToString(", ") { port ->
                                                    if (port == 554) "RTSP 554" else port.toString()
                                                }
                                                "Otevřené porty: $portsList"
                                            } else {
                                                "Žádné detekované porty"
                                            }

                                            Text(
                                                text = portsFormatted,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        FilledTonalButton(
                                            onClick = {
                                                ipText = device.ip
                                                onSelectDevice(device)
                                            },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Vybrat")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Manual Configuration Section ("Ruční konfigurace")
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Ruční konfigurace",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // IP Address
                    OutlinedTextField(
                        value = ipText,
                        onValueChange = { ipText = it },
                        label = { Text("IP adresa projektoru") },
                        placeholder = { Text("např. 192.168.1.100") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Lan,
                                contentDescription = null
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    // MAC Address
                    OutlinedTextField(
                        value = macText,
                        onValueChange = { macText = it },
                        label = { Text("MAC adresa projektoru") },
                        placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.PermDeviceInformation,
                                contentDescription = null
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    // BLE Wake Token
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = bleTokenText,
                            onValueChange = { bleTokenText = it },
                            label = { Text("BLE Wake Token (Hex)") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Bluetooth,
                                    contentDescription = null
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )

                        OutlinedButton(
                            onClick = {
                                bleTokenText = ProjectorSettings.DEFAULT_BLE_TOKEN
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Restore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Obnovit výchozí BLE token",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    // UDP Port
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it },
                        label = { Text("UDP Port") },
                        placeholder = { Text("16788") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Dns,
                                contentDescription = null
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    // Auto connect toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Automatické připojení",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Ověřit stav projektoru při spuštění",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoConnectState,
                            onCheckedChange = { autoConnectState = it }
                        )
                    }
                }
            }

            // 3. Google TV Remote API pairing card
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tv,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Google TV ovládání",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Text(
                        text = "Oficiální Remote API televize (port 6466) – ovládání funguje i bez " +
                            "povoleného ADB ladění. Při párování televize zobrazí šestimístný kód.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val statusText = when {
                        uiState.gtvPaired && uiState.gtvDeviceName != null ->
                            "Spárováno: ${uiState.gtvDeviceName} • ${uiState.gtvStatus.label}"
                        uiState.gtvPaired -> "Spárováno • ${uiState.gtvStatus.label}"
                        else -> "Nespárováno – ovládání běží přes ADB/UDP"
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (uiState.gtvPaired) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Ovládat přes ADB",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (uiState.preferAdb) "ADB (port 5555)"
                                else "Google TV API (port 6466)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.preferAdb,
                            onCheckedChange = onPreferAdbChange
                        )
                    }

                    when (uiState.gtvPairingState) {
                        GtvPairingState.AWAITING_CODE -> {
                            OutlinedTextField(
                                value = pairingCodeText,
                                onValueChange = { input ->
                                    pairingCodeText = input
                                        .uppercase()
                                        .filter { it.isDigit() || it in 'A'..'F' }
                                        .take(6)
                                },
                                label = { Text("Kód z televize") },
                                placeholder = { Text("např. A1B2C3") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Button(
                                    onClick = {
                                        onSubmitGoogleTvPairingCode(pairingCodeText)
                                        pairingCodeText = ""
                                    },
                                    enabled = pairingCodeText.length == 6,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Dokončit párování")
                                }
                                OutlinedButton(
                                    onClick = {
                                        pairingCodeText = ""
                                        onCancelGoogleTvPairing()
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Zrušit")
                                }
                            }
                        }

                        else -> {
                            OutlinedButton(
                                onClick = onDiscoverGoogleTvs,
                                enabled = !uiState.isScanning,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiFind,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (uiState.isScanning) "Hledám projektor…" else "Najít projektor")
                            }

                            if (uiState.isScanning) {
                                LinearProgressIndicator(
                                    progress = { uiState.scanProgress },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            uiState.discoveredDevices.forEach { device ->
                                OutlinedButton(
                                    onClick = { onStartGoogleTvPairingAt(device.ip) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("${device.deviceName} – ${device.ip}")
                                }
                            }

                            Button(
                                onClick = onStartGoogleTvPairing,
                                enabled = uiState.gtvPairingState != GtvPairingState.STARTING,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tv,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (uiState.gtvPairingState == GtvPairingState.STARTING) {
                                        "Čekám na televizi…"
                                    } else {
                                        "Spárovat s Google TV"
                                    }
                                )
                            }

                            if (uiState.gtvPairingState == GtvPairingState.STARTING) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }

                            if (uiState.gtvPaired) {
                                OutlinedButton(
                                    onClick = onForgetGoogleTvPairing,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Odstranit párování")
                                }
                            }
                        }
                    }

                    uiState.gtvPairingError?.let { error ->
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // 4. Save Action Button ("Uložit nastavení")
            Button(
                onClick = {
                    val portNumber = portText.toIntOrNull() ?: ProjectorSettings.DEFAULT_UDP_PORT
                    onSaveSettings(
                        ipText.trim(),
                        macText.trim(),
                        bleTokenText.trim(),
                        autoConnectState,
                        portNumber
                    )
                    Toast.makeText(context, "Nastavení bylo úspěšně uloženo", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Save,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Uložit nastavení",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Preview(showBackground = true, device = Devices.PIXEL_7)
@Composable
private fun XgimiSettingsScreenPreview() {
    XGIMIRemoteTheme {
        XgimiSettingsScreen(
            uiState = XgimiRemoteUiState(
                currentIp = "192.168.1.105",
                currentMac = "00:11:22:33:44:55",
                bleTokenHex = "51f55a6d78e450ffffff0000000b000d",
                discoveredDevices = listOf(
                    DiscoveredDevice(
                        ip = "192.168.1.105",
                        openPorts = listOf(554, 8080, 16788),
                        isLikelyXgimi = true,
                        deviceName = "XGIMI Horizon Pro"
                    ),
                    DiscoveredDevice(
                        ip = "192.168.1.120",
                        openPorts = listOf(80),
                        isLikelyXgimi = false,
                        deviceName = "Network Device"
                    )
                )
            ),
            onNavigateBack = {},
            onScanForDevices = {},
            onSelectDevice = {},
            onSaveSettings = { _, _, _, _, _ -> },
            onStartGoogleTvPairing = {},
            onStartGoogleTvPairingAt = {},
            onDiscoverGoogleTvs = {},
            onSubmitGoogleTvPairingCode = {},
            onCancelGoogleTvPairing = {},
            onForgetGoogleTvPairing = {},
            onPreferAdbChange = {},
            onClearFeedback = {}
        )
    }
}
