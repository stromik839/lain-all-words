package app.lainwords.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.core.graphics.ColorUtils
import app.lainwords.data.Settings
import app.lainwords.data.ThemeMode

enum class Shade { DARK, AMOLED, LIGHT }

fun hslColor(h: Float, s: Float, l: Float): Color {
    val arr = floatArrayOf(((h % 360) + 360) % 360, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    return Color(ColorUtils.HSLToColor(arr))
}

private fun toHsl(c: Color): FloatArray = FloatArray(3).also { ColorUtils.colorToHSL(c.toArgb(), it) }

/**
 * The whole colour scheme from one accent colour:
 * dark background with accent-tinted surfaces, pure black for AMOLED, soft white for light.
 */
fun schemeFromSeed(seed: Color, shade: Shade): ColorScheme {
    val hsl = toHsl(seed)
    val h = hsl[0]
    val s = hsl[1].coerceIn(0.15f, 0.85f)
    fun c(h: Float, s: Float, l: Float) = hslColor(h, s, l)
    return when (shade) {
        Shade.LIGHT -> {
            val bg = c(h, 0.25f, 0.97f)
            lightColorScheme(
                primary = c(h, s, 0.34f), onPrimary = Color.White,
                primaryContainer = c(h, s * 0.6f, 0.86f), onPrimaryContainer = c(h, 0.6f, 0.12f),
                secondary = c(h, s * 0.4f, 0.38f), onSecondary = Color.White,
                secondaryContainer = c(h, s * 0.35f, 0.89f), onSecondaryContainer = c(h, 0.4f, 0.14f),
                tertiary = c(h + 40, 0.4f, 0.38f), onTertiary = Color.White,
                tertiaryContainer = c(h + 40, 0.35f, 0.88f), onTertiaryContainer = c(h + 40, 0.4f, 0.14f),
                background = bg, onBackground = c(h, 0.12f, 0.10f),
                surface = bg, onSurface = c(h, 0.12f, 0.10f),
                surfaceVariant = c(h, 0.18f, 0.90f), onSurfaceVariant = c(h, 0.10f, 0.32f),
                surfaceContainerLowest = Color.White, surfaceContainerLow = c(h, 0.22f, 0.95f),
                surfaceContainer = c(h, 0.2f, 0.93f), surfaceContainerHigh = c(h, 0.18f, 0.91f),
                surfaceContainerHighest = c(h, 0.16f, 0.88f),
                outline = c(h, 0.10f, 0.50f), outlineVariant = c(h, 0.14f, 0.80f),
            )
        }
        Shade.DARK, Shade.AMOLED -> {
            val amoled = shade == Shade.AMOLED
            val bg = if (amoled) Color.Black else c(h, 0.22f, 0.055f)
            fun cont(l: Float) = if (amoled) c(h, 0.12f, l * 0.75f) else c(h, 0.20f, l)
            darkColorScheme(
                primary = c(h, minOf(s, 0.62f), 0.55f), onPrimary = c(h, 0.5f, 0.09f),
                primaryContainer = c(h, s * 0.75f, 0.20f), onPrimaryContainer = c(h, 0.5f, 0.86f),
                secondary = c(h, s * 0.45f, 0.62f), onSecondary = c(h, 0.4f, 0.10f),
                secondaryContainer = c(h, s * 0.40f, 0.17f), onSecondaryContainer = c(h, 0.3f, 0.86f),
                tertiary = c(h + 40, 0.42f, 0.64f), onTertiary = c(h + 40, 0.4f, 0.10f),
                tertiaryContainer = c(h + 40, 0.3f, 0.19f), onTertiaryContainer = c(h + 40, 0.3f, 0.86f),
                background = bg, onBackground = c(h, 0.10f, 0.91f),
                surface = bg, onSurface = c(h, 0.10f, 0.91f),
                surfaceVariant = cont(0.15f), onSurfaceVariant = c(h, 0.12f, 0.72f),
                surfaceContainerLowest = if (amoled) Color.Black else c(h, 0.22f, 0.04f),
                surfaceContainerLow = cont(0.075f), surfaceContainer = cont(0.095f),
                surfaceContainerHigh = cont(0.12f), surfaceContainerHighest = cont(0.15f),
                outline = c(h, 0.16f, 0.40f), outlineVariant = c(h, 0.18f, 0.22f),
            )
        }
    }
}

fun Settings.shade(systemDark: Boolean): Shade = when (theme) {
    ThemeMode.DARK -> Shade.DARK
    ThemeMode.AMOLED -> Shade.AMOLED
    ThemeMode.LIGHT -> Shade.LIGHT
    ThemeMode.SYSTEM -> if (systemDark) Shade.DARK else Shade.LIGHT
}

/**
 * A colour of its own for every name, the same each time (from the name's letters): who said what
 * is seen at a glance in the list of lines. Lain always gets the accent colour.
 */
fun speakerColor(name: String?, scheme: ColorScheme, dark: Boolean): Color {
    if (name.isNullOrBlank() || name == "?") return scheme.onSurfaceVariant
    if (app.lainwords.core.Cast.isLain(name)) return scheme.primary
    var hash = 0
    for (ch in name) hash = hash * 31 + ch.code
    val hue = ((hash % 360) + 360) % 360
    return hslColor(hue.toFloat(), 0.55f, if (dark) 0.70f else 0.36f)
}

@Composable
fun LainTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = remember(settings.theme, settings.accent, dark) {
        schemeFromSeed(Color(settings.accent.argb.toInt()), settings.shade(dark))
    }
    val typography = remember {
        // every text centred in its line, no extra padding of the font
        fun TextStyle.f() = copy(
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        )
        val t = Typography()
        Typography(
            displayLarge = t.displayLarge.f(), displayMedium = t.displayMedium.f(), displaySmall = t.displaySmall.f(),
            headlineLarge = t.headlineLarge.f(), headlineMedium = t.headlineMedium.f(), headlineSmall = t.headlineSmall.f(),
            titleLarge = t.titleLarge.f(), titleMedium = t.titleMedium.f(), titleSmall = t.titleSmall.f(),
            bodyLarge = t.bodyLarge.f(), bodyMedium = t.bodyMedium.f(), bodySmall = t.bodySmall.f(),
            labelLarge = t.labelLarge.f(), labelMedium = t.labelMedium.f(), labelSmall = t.labelSmall.f(),
        )
    }
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
