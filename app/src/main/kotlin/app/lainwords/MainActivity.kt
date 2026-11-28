package app.lainwords

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import app.lainwords.ui.AppRoot
import app.lainwords.ui.theme.LainTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = LainApp.instance
        setContent {
            val settings by app.settings.state.collectAsState()
            LainTheme(settings) {
                val bg = MaterialTheme.colorScheme.background.toArgb()
                val light = ColorUtils.calculateLuminance(bg) > 0.5
                LaunchedEffect(bg) { window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bg)) }
                LaunchedEffect(light) {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = light
                        isAppearanceLightNavigationBars = light
                    }
                }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    AppRoot()
                }
            }
        }
    }
}
