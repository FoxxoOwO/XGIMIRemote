package com.teres4.xgimiremote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
