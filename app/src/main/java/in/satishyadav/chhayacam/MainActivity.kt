package `in`.satishyadav.chhayacam

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.satishyadav.chhayacam.camera.CameraViewModel
import `in`.satishyadav.chhayacam.ui.CameraScreen
import `in`.satishyadav.chhayacam.ui.theme.ChhayaCamTheme

class MainActivity : ComponentActivity() {

    private val viewModel: CameraViewModel by viewModels()
    private val volumeShutterTrigger = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            ChhayaCamTheme(themeMode = uiState.themeMode) {
                CameraScreen(
                    viewModel = viewModel,
                    uiState = uiState,
                    volumeShutterTrigger = volumeShutterTrigger.intValue
                )
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val isVolumeKey = keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (isVolumeKey && viewModel.uiState.value.volumeKeyShutterEnabled) {
            if (event?.repeatCount == 0) {
                volumeShutterTrigger.intValue += 1
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        val isVolumeKey = keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (isVolumeKey && viewModel.uiState.value.volumeKeyShutterEnabled) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }
}
