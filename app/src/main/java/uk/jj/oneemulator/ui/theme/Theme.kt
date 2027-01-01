package uk.jj.oneemulator.ui.theme

import android.content.Context
import android.graphics.Typeface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Accent
import uk.jj.oneemulator.core.ThemeMode

/** Every colour a screen needs. */
@Immutable
data class Skin(
    val light: Boolean, val bg: Color, val bar: Color, val card: Color, val cardHi: Color, val line: Color,
    val text: Color, val muted: Color, val faint: Color,
    val a1: Color, val a2: Color, val onAccent: Color,
    val ok: Color, val warn: Color, val danger: Color,
) {
    val accent: Brush get() = Brush.linearGradient(listOf(a1, a2))
}

/** The two colours of an accent, a little deeper on light screens so they still read. */
fun accentOf(a: Accent, light: Boolean): Pair<Color, Color> = when (a) {
    Accent.ONE -> if (light) Color(0xFF3F5BF0) to Color(0xFFD936A8) else Color(0xFF6E8BFF) to Color(0xFFFF5FD2)
    Accent.ARCADE -> if (light) Color(0xFFD41C9F) to Color(0xFF0895B5) else Color(0xFFFF3DCB) to Color(0xFF24E5FF)
    Accent.SUNSET -> if (light) Color(0xFFE0521B) to Color(0xFFC98A00) else Color(0xFFFF7A45) to Color(0xFFFFC94D)
    Accent.OCEAN -> if (light) Color(0xFF0787AD) to Color(0xFF4A5BE0) else Color(0xFF3FD5FF) to Color(0xFF7C8CFF)
    Accent.FOREST -> if (light) Color(0xFF0B8F5C) to Color(0xFF6B8F0B) else Color(0xFF4BE3A0) to Color(0xFFC6F06B)
    Accent.MONO -> if (light) Color(0xFF16181F) to Color(0xFF4B5160) else Color(0xFFF1F3F8) to Color(0xFFB4BCCB)
}

fun skin(mode: ThemeMode, accent: Accent, phoneDark: Boolean): Skin {
    val m = if (mode == ThemeMode.AUTO) (if (phoneDark) ThemeMode.DARK else ThemeMode.LIGHT) else mode
    val (a1, a2) = accentOf(accent, m == ThemeMode.LIGHT)
    fun on(c: Color) = if (0.299f * c.red + 0.587f * c.green + 0.114f * c.blue > 0.62f) Color(0xFF0A0C14) else Color.White
    return when (m) {
        ThemeMode.LIGHT -> Skin(true, Color(0xFFF4F5FA), Color(0xFFFFFFFF), Color(0xFFFFFFFF), Color(0xFFE9ECF5), Color(0xFFDCE0EC),
            Color(0xFF10131F), Color(0xFF565D75), Color(0xFF7B829A), a1, a2, on(a1), Color(0xFF0E9F6E), Color(0xFFB76E00), Color(0xFFD92D4A))
        ThemeMode.BLACK -> Skin(false, Color(0xFF000000), Color(0xFF08090D), Color(0xFF0E1016), Color(0xFF181B25), Color(0xFF242838),
            Color(0xFFF4F5FA), Color(0xFFA2A9BF), Color(0xFF7D849C), a1, a2, on(a1), Color(0xFF34D399), Color(0xFFFFB547), Color(0xFFFF6B7F))
        else -> Skin(false, Color(0xFF070913), Color(0xFF0C0F1D), Color(0xFF121628), Color(0xFF1B2139), Color(0xFF2A3150),
            Color(0xFFF2F4FC), Color(0xFFA6AECB), Color(0xFF8189A8), a1, a2, on(a1), Color(0xFF34D399), Color(0xFFFFB547), Color(0xFFFF6B7F))
    }
}

val LocalSkin = staticCompositionLocalOf { skin(ThemeMode.DARK, Accent.ONE, true) }
/** True when lighter animations should be used (Settings, or animations switched off on the phone). */
val LocalCalm = staticCompositionLocalOf { false }

/**
 * The app's own letters at one weight. Russian letters come from Onest, which sits well beside it; any others (Chinese, Hindi) come
 * from the phone, and have to be asked for at the same weight or they arrive hair-thin.
 */
private class Letters(override val weight: FontWeight) : AndroidFont(FontLoadingStrategy.Blocking, Load, FontVariation.Settings()) {
    override val style = FontStyle.Normal
    override fun equals(other: Any?) = other is Letters && other.weight == weight
    override fun hashCode() = weight.hashCode()

    private object Load : TypefaceLoader {
        private val made = java.util.concurrent.ConcurrentHashMap<Int, Typeface>()
        override fun loadBlocking(context: Context, font: AndroidFont): Typeface = made.getOrPut(font.weight.weight) {
            val w = font.weight.weight
            fun family(id: Int) = android.graphics.fonts.FontFamily.Builder(android.graphics.fonts.Font.Builder(context.resources, id).setWeight(w).setFontVariationSettings("'wght' $w").build()).build()
            Typeface.CustomFallbackBuilder(family(R.font.outfit)).addCustomFallback(family(R.font.onest)).setSystemFallback("sans-serif").setStyle(android.graphics.fonts.FontStyle(w, android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT)).build()
        }
        override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface = loadBlocking(context, font)
    }
}
val Outfit = FontFamily(listOf(300, 400, 500, 600, 700, 800, 900).map { Letters(FontWeight(it)) })

private fun t(size: Int, weight: Int, line: Int, spacing: TextUnit = 0.sp) =
    TextStyle(fontFamily = Outfit, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing, platformStyle = PlatformTextStyle(includeFontPadding = false))

/** The sizes. [apart]: letters may be set a little closer or wider, which Hindi, whose letters join, can't have. */
private fun sizes(apart: Boolean) = if (apart) spaced else spaced.run {
    fun TextStyle.j() = copy(letterSpacing = 0.sp)
    Typography(displayLarge.j(), displayMedium.j(), displaySmall.j(), headlineLarge.j(), headlineMedium.j(), headlineSmall.j(), titleLarge.j(), titleMedium.j(), titleSmall.j(),
        bodyLarge.j(), bodyMedium.j(), bodySmall.j(), labelLarge.j(), labelMedium.j(), labelSmall.j())
}
private val spaced = Typography(
    displayLarge = t(48, 900, 50, (-1.2).sp), displayMedium = t(38, 800, 41, (-0.9).sp), displaySmall = t(31, 800, 35, (-0.7).sp),
    headlineLarge = t(28, 700, 33, (-0.4).sp), headlineMedium = t(23, 700, 28, (-0.2).sp), headlineSmall = t(20, 700, 25, (-0.1).sp),
    titleLarge = t(18, 600, 23), titleMedium = t(16, 600, 21), titleSmall = t(14, 600, 18),
    bodyLarge = t(16, 400, 23), bodyMedium = t(14, 400, 20), bodySmall = t(12, 400, 16),
    labelLarge = t(15, 600, 19, 0.1.sp), labelMedium = t(12, 600, 15, 0.2.sp), labelSmall = t(10, 700, 13, 0.6.sp),
)

@Composable
fun OneTheme(mode: ThemeMode, accent: Accent, calm: Boolean, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val s = remember(mode, accent, dark) { skin(mode, accent, dark) }
    val joined = LocalResources.current.configuration.locales[0].language == "hi"; val type = remember(joined) { sizes(!joined) }
    val scheme = (if (s.light) lightColorScheme() else darkColorScheme()).copy(
        primary = s.a1, onPrimary = s.onAccent, secondary = s.a2, background = s.bg, onBackground = s.text, surface = s.card, onSurface = s.text,
        surfaceVariant = s.cardHi, onSurfaceVariant = s.muted, surfaceContainer = s.card, surfaceContainerHigh = s.cardHi, surfaceContainerHighest = s.cardHi, surfaceContainerLow = s.card,
        outline = s.line, outlineVariant = s.line, error = s.danger, primaryContainer = s.a1.copy(alpha = 0.22f), onPrimaryContainer = s.text, secondaryContainer = s.a1.copy(alpha = 0.22f), onSecondaryContainer = s.text)
    // Every language here runs from the left, whatever the phone itself does.
    CompositionLocalProvider(LocalSkin provides s, LocalCalm provides calm, LocalLayoutDirection provides LayoutDirection.Ltr) { MaterialTheme(colorScheme = scheme, typography = type, content = content) }
}
