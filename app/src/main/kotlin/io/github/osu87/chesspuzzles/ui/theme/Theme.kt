package io.github.osu87.chesspuzzles.ui.theme

import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import io.github.osu87.chesspuzzles.data.settings.AccentColor

/**
 * The colours one accent sets, in light and dark. Everything not set here keeps the Material 3
 * default. The secondary container colours are set too, because selected chips use them.
 */
private class AccentColors(
    val primary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val darkPrimary: Color,
    val darkOnPrimary: Color,
    val darkPrimaryContainer: Color,
    val darkSecondaryContainer: Color,
) {
    val light: ColorScheme = lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
    )

    val dark: ColorScheme = darkColorScheme(
        primary = darkPrimary,
        onPrimary = darkOnPrimary,
        primaryContainer = darkPrimaryContainer,
        onPrimaryContainer = primaryContainer,
        secondaryContainer = darkSecondaryContainer,
        onSecondaryContainer = secondaryContainer,
    )
}

private val Accents: Map<AccentColor, AccentColors> = mapOf(
    // The greens match the launcher icon.
    AccentColor.Green to AccentColors(
        primary = Color(0xFF2F6F4C),
        primaryContainer = Color(0xFFB3F1C9),
        onPrimaryContainer = Color(0xFF002112),
        secondaryContainer = Color(0xFFD0E8D7),
        onSecondaryContainer = Color(0xFF0B1F14),
        darkPrimary = Color(0xFF98D5AE),
        darkOnPrimary = Color(0xFF003822),
        darkPrimaryContainer = Color(0xFF145235),
        darkSecondaryContainer = Color(0xFF374B3E),
    ),
    AccentColor.Blue to AccentColors(
        primary = Color(0xFF2B5EA7),
        primaryContainer = Color(0xFFD6E3FF),
        onPrimaryContainer = Color(0xFF001B3E),
        secondaryContainer = Color(0xFFDAE2F9),
        onSecondaryContainer = Color(0xFF131C2B),
        darkPrimary = Color(0xFFA9C7FF),
        darkOnPrimary = Color(0xFF003063),
        darkPrimaryContainer = Color(0xFF0B458C),
        darkSecondaryContainer = Color(0xFF3E4759),
    ),
    AccentColor.Purple to AccentColors(
        primary = Color(0xFF6A4FA3),
        primaryContainer = Color(0xFFEBDDFF),
        onPrimaryContainer = Color(0xFF25005A),
        secondaryContainer = Color(0xFFE9DEF8),
        onSecondaryContainer = Color(0xFF1F182B),
        darkPrimary = Color(0xFFD3BBFF),
        darkOnPrimary = Color(0xFF3B1E71),
        darkPrimaryContainer = Color(0xFF523789),
        darkSecondaryContainer = Color(0xFF4A4458),
    ),
    AccentColor.Orange to AccentColors(
        primary = Color(0xFF8F4C00),
        primaryContainer = Color(0xFFFFDCC2),
        onPrimaryContainer = Color(0xFF2E1500),
        secondaryContainer = Color(0xFFF9DEC9),
        onSecondaryContainer = Color(0xFF2A1708),
        darkPrimary = Color(0xFFFFB77C),
        darkOnPrimary = Color(0xFF4D2600),
        darkPrimaryContainer = Color(0xFF6D3900),
        darkSecondaryContainer = Color(0xFF5A4232),
    ),
    AccentColor.Red to AccentColors(
        primary = Color(0xFF9C4146),
        primaryContainer = Color(0xFFFFDADA),
        onPrimaryContainer = Color(0xFF40000B),
        secondaryContainer = Color(0xFFFFDAD9),
        onSecondaryContainer = Color(0xFF2C1515),
        darkPrimary = Color(0xFFFFB3B4),
        darkOnPrimary = Color(0xFF5F1320),
        darkPrimaryContainer = Color(0xFF7E2A30),
        darkSecondaryContainer = Color(0xFF5C3F3F),
    ),
)

/** The colour that stands for [accent] in a picker: its primary colour in the light or [dark] theme. */
fun accentSwatch(accent: AccentColor, dark: Boolean): Color =
    Accents.getValue(accent).let { if (dark) it.darkPrimary else it.primary }

/** Whether this phone can take its colours from the wallpaper (Material You): Android 12 and later. */
@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
fun dynamicColorAvailable(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * The app's Material 3 theme.
 *
 * @param darkTheme dark colours; follows the phone unless told otherwise
 * @param accent the accent colour
 * @param dynamicColor take the colours from the wallpaper instead of [accent]. Only on Android 12
 *   and later: before that it is ignored
 */
@Composable
fun ChessPuzzlesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accent: AccentColor = AccentColor.Green,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = when {
        dynamicColor && dynamicColorAvailable() -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> Accents.getValue(accent).let { if (darkTheme) it.dark else it.light }
    }
    MaterialTheme(colorScheme = colors, content = content)
}
