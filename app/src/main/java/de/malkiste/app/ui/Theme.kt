package de.malkiste.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.malkiste.app.R
import de.malkiste.app.data.ThemeMode
import kotlin.math.max
import kotlin.math.min

private val Light = lightColorScheme(
    primary = Color(0xFF00666B), onPrimary = Color.White,
    primaryContainer = Color(0xFFBFE9E8), onPrimaryContainer = Color(0xFF00373A),
    secondary = Color(0xFF00666B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFBFE9E8), onSecondaryContainer = Color(0xFF00373A),
    background = Color(0xFFF3F6F6), onBackground = Color(0xFF161D1D),
    surface = Color(0xFFF3F6F6), onSurface = Color(0xFF161D1D),
    surfaceVariant = Color(0xFFBFD6D6), onSurfaceVariant = Color(0xFF3F4949),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF3F6F6), surfaceContainer = Color(0xFFE9EFEF),
    surfaceContainerHigh = Color(0xFFE3EAEA), surfaceContainerHighest = Color(0xFFD8E1E1),
    outline = Color(0xFF6F7979), outlineVariant = Color(0xFFB9C7C7),
    inverseSurface = Color(0xFF2B3232), inverseOnSurface = Color(0xFFECF2F2), inversePrimary = Color(0xFF7FD4D8),
    error = Color(0xFFB3261E), onError = Color.White, scrim = Color.Black,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF7FD4D8), onPrimary = Color(0xFF00373A),
    primaryContainer = Color(0xFF004F53), onPrimaryContainer = Color(0xFFBFE9E8),
    secondary = Color(0xFF7FD4D8), onSecondary = Color(0xFF00373A),
    secondaryContainer = Color(0xFF004F53), onSecondaryContainer = Color(0xFFBFE9E8),
    background = Color(0xFF0E1414), onBackground = Color(0xFFDEE4E4),
    surface = Color(0xFF0E1414), onSurface = Color(0xFFDEE4E4),
    surfaceVariant = Color(0xFF3A4C4D), onSurfaceVariant = Color(0xFFBEC9C9),
    surfaceContainerLowest = Color(0xFF1A2222), surfaceContainerLow = Color(0xFF141B1B), surfaceContainer = Color(0xFF1E2727),
    surfaceContainerHigh = Color(0xFF283232), surfaceContainerHighest = Color(0xFF333E3E),
    outline = Color(0xFF889393), outlineVariant = Color(0xFF445050),
    inverseSurface = Color(0xFFDEE4E4), inverseOnSurface = Color(0xFF2B3232), inversePrimary = Color(0xFF00666B),
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410), scrim = Color.Black,
)

@OptIn(ExperimentalTextApi::class)
private fun figtree(w: Int) = Font(R.font.figtree, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Figtree = FontFamily(figtree(500), figtree(600), figtree(700))

private val type = Typography().run {
    fun TextStyle.f(w: FontWeight = FontWeight.Medium) = copy(fontFamily = Figtree, fontWeight = w, letterSpacing = 0.sp)
    val s = FontWeight.SemiBold
    copy(
        displayLarge = displayLarge.f(s), displayMedium = displayMedium.f(s), displaySmall = displaySmall.f(s),
        headlineLarge = headlineLarge.f(s), headlineMedium = headlineMedium.f(s), headlineSmall = headlineSmall.f(s),
        titleLarge = titleLarge.f(s), titleMedium = titleMedium.f(s), titleSmall = titleSmall.f(s),
        bodyLarge = bodyLarge.f(), bodyMedium = bodyMedium.f(), bodySmall = bodySmall.f(),
        labelLarge = labelLarge.f(s), labelMedium = labelMedium.f(s), labelSmall = labelSmall.f(s),
    )
}

/**
 * Die Oberfläche ist für mindestens 1200 x 740 dp gezeichnet. Auf kleineren oder grob skalierten Bildschirmen wird
 * alles gleichmäßig verkleinert, statt dass Knöpfe abgeschnitten werden.
 */
fun uiDensity(width: Int, height: Int, density: Float): Float =
    if (width == 0 || height == 0) density else minOf(density, max(width, height) / 1200f, min(width, height) / 740f)

val LocalDark = staticCompositionLocalOf { false }

@Composable
fun MalkisteTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.AUTO -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val system = LocalDensity.current
        val density = Density(uiDensity(constraints.maxWidth, constraints.maxHeight, system.density), min(system.fontScale, 1.1f))
        // Ein Stift wackelt beim Tippen: erst ab einem deutlichen Weg gilt es als Schieben
        val touch = LocalViewConfiguration.current
        val calm = remember(touch, density) { object : ViewConfiguration by touch { override val touchSlop = 18 * density.density; override val longPressTimeoutMillis = 420L } }
        CompositionLocalProvider(LocalDark provides dark, LocalDensity provides density, LocalViewConfiguration provides calm) {
            MaterialTheme(if (dark) Dark else Light, Shapes(large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp)), type, content)
        }
    }
}
