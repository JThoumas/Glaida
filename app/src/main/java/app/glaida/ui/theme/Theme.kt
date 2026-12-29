package app.glaida.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.glaida.data.P
import app.glaida.data.Settings
import com.materialkolor.PaletteStyle
import com.materialkolor.rememberDynamicColorScheme

private val GlaidaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private fun paletteStyle(name: String) = when (name) {
    "vibrant" -> PaletteStyle.Vibrant
    "fruit" -> PaletteStyle.FruitSalad
    "neutral" -> PaletteStyle.Neutral
    "mono" -> PaletteStyle.Monochrome
    else -> PaletteStyle.TonalSpot
}

/** For something that worked. The theme's own colors can be any, also red. */
val ColorScheme.success: Color get() = if (surface.luminance() < 0.5f) Color(0xFF81C995) else Color(0xFF146C2E)

@Composable
fun GlaidaTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = when (settings[P.darkTheme]) {
        "on" -> true
        "off" -> false
        else -> isSystemInDarkTheme()
    }
    val ctx = LocalContext.current
    val pureBlack = settings[P.pureBlack] && dark
    val useDynamic = settings[P.dynamicColor] && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val seeded = rememberDynamicColorScheme(
        seedColor = Color(settings[P.accent]),
        isDark = dark,
        isAmoled = pureBlack,
        style = paletteStyle(settings[P.paletteStyle]),
        contrastLevel = if (settings[P.highContrast]) 1.0 else 0.0,
    )

    var scheme: ColorScheme = when {
        useDynamic && dark -> dynamicDarkColorScheme(ctx)
        useDynamic -> dynamicLightColorScheme(ctx)
        else -> seeded
    }
    if (pureBlack) {
        scheme = scheme.copy(
            background = Color.Black, surface = Color.Black,
            surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0B0B0B),
            surfaceContainer = Color(0xFF121212), surfaceContainerHigh = Color(0xFF1A1A1A),
            surfaceContainerHighest = Color(0xFF222222),
        )
    }
    MaterialTheme(colorScheme = scheme, shapes = GlaidaShapes, content = content)
}
