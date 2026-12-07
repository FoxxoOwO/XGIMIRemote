package com.teres4.xgimiremote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.teres4.xgimiremote.model.XgimiRemoteUiState
import com.teres4.xgimiremote.viewmodel.XgimiRemoteViewModel

enum class XgimiScreen {
    REMOTE,
    SETTINGS
}

@Composable
fun XgimiApp(
    viewModel: XgimiRemoteViewModel,
    uiState: XgimiRemoteUiState,
    modifier: Modifier = Modifier,
) {
    var currentScreen by remember { mutableStateOf(XgimiScreen.REMOTE) }

    if (currentScreen == XgimiScreen.SETTINGS) {
        BackHandler {
            currentScreen = XgimiScreen.REMOTE
        }
    }

    AnimatedContent(
        targetState = currentScreen,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "ScreenTransition",
        modifier = modifier,
    ) { screen ->
        when (screen) {
            XgimiScreen.REMOTE -> {
                XgimiRemoteScreen(
                    uiState = uiState,
                    onSendCommand = { command -> viewModel.sendCommand(command) },
                    onSendPowerOnBle = { viewModel.sendPowerOnBle() },
                    onProbePowerState = { viewModel.probePowerState() },
                    onNavigateToSettings = {
                        currentScreen = XgimiScreen.SETTINGS
                    },
                    onClearFeedback = { viewModel.clearFeedbackMessage() },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            XgimiScreen.SETTINGS -> {
                XgimiSettingsScreen(
                    uiState = uiState,
                    onNavigateBack = {
                        currentScreen = XgimiScreen.REMOTE
                    },
                    onScanForDevices = { viewModel.scanForDevices() },
                    onSelectDevice = { device -> viewModel.selectDiscoveredDevice(device) },
                    onSaveSettings = { ip, mac, bleTokenHex, autoConnect, port ->
                        viewModel.saveSettings(ip, mac, bleTokenHex, autoConnect, port)
                    },
                    onStartGoogleTvPairing = { viewModel.startGoogleTvPairing() },
                    onStartGoogleTvPairingAt = { ip -> viewModel.startGoogleTvPairing(ip) },
                    onDiscoverGoogleTvs = { viewModel.discoverGoogleTvs() },
                    onSubmitGoogleTvPairingCode = { code -> viewModel.submitGoogleTvPairingCode(code) },
                    onCancelGoogleTvPairing = { viewModel.cancelGoogleTvPairing() },
                    onForgetGoogleTvPairing = { viewModel.forgetGoogleTvPairing() },
                    onPreferAdbChange = { viewModel.setPreferAdb(it) },
                    onClearFeedback = { viewModel.clearFeedbackMessage() },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
