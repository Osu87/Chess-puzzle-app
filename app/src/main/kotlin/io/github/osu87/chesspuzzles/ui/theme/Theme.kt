package io.github.osu87.chesspuzzles.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The greens match the launcher icon. Everything not set here keeps the Material 3 default.
private val LightColors = lightColorScheme(
    primary = Color(0xFF2F6F4C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB3F1C9),
    onPrimaryContainer = Color(0xFF002112),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF98D5AE),
    onPrimary = Color(0xFF003822),
    primaryContainer = Color(0xFF145235),
    onPrimaryContainer = Color(0xFFB3F1C9),
)

/** The app's Material 3 theme. Follows the phone's light or dark setting unless told otherwise. */
@Composable
fun ChessPuzzlesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
