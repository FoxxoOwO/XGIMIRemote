package com.teres4.xgimiremote.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.teres4.xgimiremote.model.BleWakeStatus
import com.teres4.xgimiremote.model.ConnectionState
import com.teres4.xgimiremote.model.PowerState
import com.teres4.xgimiremote.model.XgimiCommand
import com.teres4.xgimiremote.model.XgimiRemoteUiState
import com.teres4.xgimiremote.ui.theme.StatusAmber
import com.teres4.xgimiremote.ui.theme.StatusAmberContainer
import com.teres4.xgimiremote.ui.theme.StatusGray
import com.teres4.xgimiremote.ui.theme.StatusGrayContainer
import com.teres4.xgimiremote.ui.theme.StatusGreen
import com.teres4.xgimiremote.ui.theme.StatusGreenContainer
import com.teres4.xgimiremote.ui.theme.StatusOnAmberContainer
import com.teres4.xgimiremote.ui.theme.StatusOnGrayContainer
import com.teres4.xgimiremote.ui.theme.StatusOnGreenContainer
import com.teres4.xgimiremote.ui.theme.XGIMIRemoteTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XgimiRemoteScreen(
    uiState: XgimiRemoteUiState,
    onSendCommand: (XgimiCommand) -> Unit,
    onSendPowerOnBle: () -> Unit,
    onProbePowerState: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onClearFeedback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showPowerOffDialog by remember { mutableStateOf(value = false) }

    // Bluetooth permission request launcher
    val bluetoothPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
        )
    } else {
        arrayOf(
            Manifest.permission.BLUETOOTH,
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissions ->
        val allGranted = permissions.values.all { it }
        if (allGranted) {
            onSendPowerOnBle()
        } else {
            // Permission denied
            snackbarHostState.currentSnackbarData?.dismiss()
        }
    }

    fun handleBlePowerOn() {
        val missingPermissions = bluetoothPermissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isEmpty()) {
            onSendPowerOnBle()
        } else {
            permissionLauncher.launch(missingPermissions.toTypedArray())
        }
    }

    // Show snackbar feedback messages
    LaunchedEffect(uiState.feedbackMessage) {
        uiState.feedbackMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            onClearFeedback()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "XGIMI Ovladač",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (uiState.currentIp.isNotBlank()) "IP: ${uiState.currentIp}" else "IP není nastaveno",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Nastavení",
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
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Status & Power Card
            PowerStatusCard(
                uiState = uiState,
                onBlePowerOn = { handleBlePowerOn() },
                onRequestPowerOff = { showPowerOffDialog = true },
                onRefreshStatus = onProbePowerState
            )

            // 2. Navigation Row (Zpět, Domů, Menu, Zdroj)
            NavigationRowSection(
                onSendCommand = { command ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSendCommand(command)
                }
            )

            // 3. Expressive Directional D-Pad
            ExpressiveDPad(
                onSendCommand = { command ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSendCommand(command)
                }
            )

            // 4. Volume Control Bar
            VolumeControlSection(
                onSendCommand = { command ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSendCommand(command)
                }
            )

            // 5. Focus & Image Controls
            FocusControlSection(
                onSendCommand = { command ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSendCommand(command)
                }
            )

            Spacer(modifier = Modifier.height(16.dp))
        }

        // Power Off Confirmation Dialog
        if (showPowerOffDialog) {
            AlertDialog(
                onDismissRequest = { showPowerOffDialog = false },
                title = { Text(text = "Vypnout projektor?") },
                text = { Text(text = "Opravdu chcete poslat příkaz k vypnutí projektoru XGIMI?") },
                confirmButton = {
                    Button(
                        onClick = {
                            showPowerOffDialog = false
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSendCommand(XgimiCommand.POWER_OFF)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text("Vypnout")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showPowerOffDialog = false }) {
                        Text("Zrušit")
                    }
                }
            )
        }
    }
}

/**
 * 1. Power Status & Power Control Card
 */
@Composable
fun PowerStatusCard(
    uiState: XgimiRemoteUiState,
    onBlePowerOn: () -> Unit,
    onRequestPowerOff: () -> Unit,
    onRefreshStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top status line
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Status Badge
                PowerStateBadge(powerState = uiState.powerState, connectionState = uiState.connectionState)

                IconButton(
                    onClick = onRefreshStatus,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Obnovit stav",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Power Action Buttons Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // BLE Power On Button
                val isAdvertising = uiState.bleWakeStatus == BleWakeStatus.ADVERTISING

                // Pulsing animation for BLE wake advertising
                val infiniteTransition = rememberInfiniteTransition(label = "pulse")
                val pulseAlpha by infiniteTransition.animateFloat(
                    initialValue = 0.4f,
                    targetValue = 1.0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(800, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "alpha"
                )

                val bleButtonBorderModifier = if (isAdvertising) {
                    Modifier.border(
                        width = 2.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = pulseAlpha),
                        shape = MaterialTheme.shapes.medium
                    )
                } else {
                    Modifier
                }

                Button(
                    onClick = onBlePowerOn,
                    modifier = Modifier
                        .weight(1f)
                        .then(bleButtonBorderModifier),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isAdvertising) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.primary,
                        contentColor = if (isAdvertising) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.BluetoothSearching,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isAdvertising) {
                                "BLE Wake (${(uiState.bleWakeRemainingMs / 1000) + 1}s)"
                            } else {
                                "Zapnout (BLE)"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                // Power Off Button
                OutlinedButton(
                    onClick = onRequestPowerOff,
                    modifier = Modifier.weight(1f),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Vypnout",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PowerStateBadge(
    powerState: PowerState,
    connectionState: ConnectionState,
    modifier: Modifier = Modifier
) {
    val (badgeBg, badgeFg, text, indicatorColor) = when {
        connectionState == ConnectionState.CONNECTING -> {
            Tuple4(
                StatusGrayContainer,
                StatusOnGrayContainer,
                "Připojování...",
                StatusGray
            )
        }
        powerState == PowerState.ON -> {
            Tuple4(
                StatusGreenContainer,
                StatusOnGreenContainer,
                "Zapnuto",
                StatusGreen
            )
        }
        powerState == PowerState.OFF -> {
            Tuple4(
                StatusAmberContainer,
                StatusOnAmberContainer,
                "Standby",
                StatusAmber
            )
        }
        else -> {
            Tuple4(
                StatusGrayContainer,
                StatusOnGrayContainer,
                "Neznámý stav",
                StatusGray
            )
        }
    }

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = badgeBg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(indicatorColor)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = badgeFg
            )
        }
    }
}

private data class Tuple4<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

/**
 * 2. Navigation Row (Zpět, Domů, Menu, Zdroj)
 */
@Composable
fun NavigationRowSection(
    onSendCommand: (XgimiCommand) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                label = "Zpět",
                onClick = { onSendCommand(XgimiCommand.BACK) }
            )
            NavButton(
                icon = Icons.Rounded.Home,
                label = "Domů",
                onClick = { onSendCommand(XgimiCommand.HOME) }
            )
            NavButton(
                icon = Icons.Rounded.Menu,
                label = "Menu",
                onClick = { onSendCommand(XgimiCommand.MENU) }
            )
            NavButton(
                icon = Icons.Rounded.Tv,
                label = "Zdroj",
                onClick = { onSendCommand(XgimiCommand.CHOOSE_SOURCE) }
            )
        }
    }
}

@Composable
fun NavButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1.0f,
        label = "navButtonScale"
    )

    Column(
        modifier = modifier
            .scale(scale)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * 3. Expressive Directional D-Pad with OK Button
 */
@Composable
fun ExpressiveDPad(
    onSendCommand: (XgimiCommand) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.size(260.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 6.dp,
        shadowElevation = 4.dp
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            // Directional Buttons Layout
            // UP
            DPadButton(
                icon = Icons.Rounded.KeyboardArrowUp,
                contentDescription = "Nahoru",
                onClick = { onSendCommand(XgimiCommand.UP) },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
            )

            // DOWN
            DPadButton(
                icon = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Dolů",
                onClick = { onSendCommand(XgimiCommand.DOWN) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
            )

            // LEFT
            DPadButton(
                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = "Doleva",
                onClick = { onSendCommand(XgimiCommand.LEFT) },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 12.dp)
            )

            // RIGHT
            DPadButton(
                icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Doprava",
                onClick = { onSendCommand(XgimiCommand.RIGHT) },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
            )

            // OK Center Button
            val okInteractionSource = remember { MutableInteractionSource() }
            val isOkPressed by okInteractionSource.collectIsPressedAsState()
            val okScale by animateFloatAsState(
                targetValue = if (isOkPressed) 0.90f else 1.0f,
                label = "okScale"
            )

            Surface(
                modifier = Modifier
                    .size(80.dp)
                    .scale(okScale)
                    .clickable(
                        interactionSource = okInteractionSource,
                        indication = null,
                    ) {
                        onSendCommand(XgimiCommand.OK)
                    },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                tonalElevation = 8.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "OK",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}

@Composable
fun DPadButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.85f else 1.0f,
        label = "dpadScale"
    )

    Surface(
        modifier = modifier
            .size(56.dp)
            .scale(scale)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = CircleShape,
        color = if (isPressed) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (isPressed) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp)
            )
        }
    }
}

/**
 * 4. Volume Control Bar / Section
 */
@Composable
fun VolumeControlSection(
    onSendCommand: (XgimiCommand) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Mute Button
            val muteInteractionSource = remember { MutableInteractionSource() }
            val isMutePressed by muteInteractionSource.collectIsPressedAsState()
            val muteScale by animateFloatAsState(if (isMutePressed) 0.88f else 1.0f, label = "muteScale")

            Surface(
                modifier = Modifier
                    .scale(muteScale)
                    .clickable(
                        interactionSource = muteInteractionSource,
                        indication = null,
                    ) {
                        onSendCommand(XgimiCommand.VOLUME_MUTE)
                    },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                        contentDescription = "Ztlumit",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Ztlumit",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Volume Label & Controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Hlasitost",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 4.dp)
                )

                // Volume Down (-)
                val volDownInteraction = remember { MutableInteractionSource() }
                val isVolDownPressed by volDownInteraction.collectIsPressedAsState()
                val volDownScale by animateFloatAsState(if (isVolDownPressed) 0.85f else 1.0f, label = "volDown")

                Surface(
                    modifier = Modifier
                        .size(44.dp)
                        .scale(volDownScale)
                        .clickable(
                            interactionSource = volDownInteraction,
                            indication = null,
                        ) {
                            onSendCommand(XgimiCommand.VOLUME_DOWN)
                        },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Snížit hlasitost",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                // Volume Up (+)
                val volUpInteraction = remember { MutableInteractionSource() }
                val isVolUpPressed by volUpInteraction.collectIsPressedAsState()
                val volUpScale by animateFloatAsState(if (isVolUpPressed) 0.85f else 1.0f, label = "volUp")

                Surface(
                    modifier = Modifier
                        .size(44.dp)
                        .scale(volUpScale)
                        .clickable(
                            interactionSource = volUpInteraction,
                            indication = null,
                        ) {
                            onSendCommand(XgimiCommand.VOLUME_UP)
                        },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Zvýšit hlasitost",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }
    }
}

/**
 * 5. Focus & Special Image Controls Section
 */
@Composable
fun FocusControlSection(
    onSendCommand: (XgimiCommand) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Zaostření obrazu",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Auto Focus Button
                FilledTonalButton(
                    onClick = { onSendCommand(XgimiCommand.AUTOFOCUS) },
                    modifier = Modifier.weight(1.3f),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CenterFocusStrong,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Autofokus",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                // Manual Focus (-)
                OutlinedButton(
                    onClick = { onSendCommand(XgimiCommand.MANUAL_FOCUS_LEFT) },
                    modifier = Modifier.weight(1f),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RemoveCircleOutline,
                        contentDescription = "Fokus -",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "Fokus -", fontSize = 11.sp, maxLines = 1)
                }

                // Manual Focus (+)
                OutlinedButton(
                    onClick = { onSendCommand(XgimiCommand.MANUAL_FOCUS_RIGHT) },
                    modifier = Modifier.weight(1f),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddCircleOutline,
                        contentDescription = "Fokus +",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "Fokus +", fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

// Preview
@Preview(showBackground = true, device = Devices.PIXEL_7)
@Composable
fun XgimiRemoteScreenPreview() {
    XGIMIRemoteTheme(darkTheme = true) {
        XgimiRemoteScreen(
            uiState = XgimiRemoteUiState(
                connectionState = ConnectionState.CONNECTED,
                powerState = PowerState.ON,
                currentIp = "192.168.1.105",
                bleWakeStatus = BleWakeStatus.IDLE
            ),
            onSendCommand = {},
            onSendPowerOnBle = {},
            onProbePowerState = {},
            onNavigateToSettings = {},
            onClearFeedback = {}
        )
    }
}
