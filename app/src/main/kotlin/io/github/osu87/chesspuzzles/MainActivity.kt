package io.github.osu87.chesspuzzles

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.osu87.chesspuzzles.data.settings.Settings
import io.github.osu87.chesspuzzles.data.settings.ThemeMode
import io.github.osu87.chesspuzzles.ui.ChessPuzzlesAppUi
import io.github.osu87.chesspuzzles.ui.theme.ChessPuzzlesTheme

/** The app's one activity. The screens are Compose destinations (see `ChessPuzzlesAppUi`). */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settingsFlow = appContainer.settings.settings
        setContent {
            // Nothing is drawn until the settings are read (a few milliseconds), so the app never
            // shows itself in the wrong colours first.
            val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            settings?.let { current -> Themed(current) }
        }
    }
}

/** The app in the colours [settings] ask for. */
@Composable
private fun ComponentActivity.Themed(settings: Settings) {
    val dark = isDark(settings)
    LaunchedEffect(dark) {
        // The status and navigation bar icons follow the app's own light or dark setting.
        val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
    ChessPuzzlesTheme(darkTheme = dark, accent = settings.accent, dynamicColor = settings.dynamicColor) {
        ChessPuzzlesAppUi(initialSettings = settings)
    }
}

@Composable
private fun isDark(settings: Settings): Boolean = when (settings.themeMode) {
    ThemeMode.System -> isSystemInDarkTheme()
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}
