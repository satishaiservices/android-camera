package `in`.satishyadav.chhayacam

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import `in`.satishyadav.chhayacam.camera.CameraViewModel
import `in`.satishyadav.chhayacam.ui.CameraScreen
import `in`.satishyadav.chhayacam.ui.theme.ChhayaCamTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val viewModel: CameraViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            ChhayaCamTheme(themeMode = uiState.themeMode) {
                CameraScreen(viewModel = viewModel, uiState = uiState)
            }
        }
    }
}
