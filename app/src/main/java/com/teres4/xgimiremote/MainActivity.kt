package com.teres4.xgimiremote

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.teres4.xgimiremote.ui.XgimiApp
import com.teres4.xgimiremote.ui.theme.XGIMIRemoteTheme
import com.teres4.xgimiremote.viewmodel.XgimiRemoteViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: XgimiRemoteViewModel by viewModels {
        XgimiRemoteViewModel.Factory(application)
    }

    private val localNetworkPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // Android 17 blocks all LAN traffic until this runtime permission is granted.
    private fun ensureLocalNetworkPermission() {
        if (Build.VERSION.SDK_INT < 37) return
        val permission = "android.permission.ACCESS_LOCAL_NETWORK"
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            localNetworkPermission.launch(permission)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensureLocalNetworkPermission()
        enableEdgeToEdge()
        setContent {
            XGIMIRemoteTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                XgimiApp(
                    viewModel = viewModel,
                    uiState = uiState,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
