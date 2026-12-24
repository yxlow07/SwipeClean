package app.swipeclean

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.swipeclean.ui.theme.AppTheme
import app.swipeclean.ui.theme.tokensFor

class MainActivity : ComponentActivity() {
    private val model: LibraryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val loaded by model.settings.collectAsStateWithLifecycle()
            // Wait for the saved theme so the first frame is not the wrong colour.
            val settings = loaded ?: return@setContent
            val tokens = tokensFor(settings.theme, settings.accent)
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !tokens.dark
                    isAppearanceLightNavigationBars = !tokens.dark
                }
            }
            AppTheme(tokens) { AppRoot(model, settings) }
        }
    }

    override fun onResume() {
        super.onResume()
        // Access can be changed in system settings while the app is in the background.
        model.refreshAccess()
    }
}
