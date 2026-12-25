package online.captnuu.dcc

import android.content.SharedPreferences
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

@Immutable
data class DccColors(
    val dark: Boolean,
    val bg: Color,
    val sf: Color,
    val sf2: Color,
    val ln: Color,
    val ink: Color,
    val mu: Color,
    val ac: Color,
    val onac: Color,
    val acs: Color,
    val school: Color,
    val work: Color,
    val personal: Color,
    val club: Color,
    val bad: Color,
    val bads: Color,
    val scrim: Color,
)

internal val darkPalette = DccColors(
    dark = true,
    bg = Color(0xFF10111D),
    sf = Color(0xFF1A1B2C),
    sf2 = Color(0xFF252740),
    ln = Color(0xFF33354F),
    ink = Color(0xFFECECF6),
    mu = Color(0xFFA9ABC4),
    ac = Color(0xFFB4A5F5),
    onac = Color(0xFF1B1433),
    acs = Color(0xFF2E2A4C),
    school = Color(0xFF8CC4F2),
    work = Color(0xFFEDB56F),
    personal = Color(0xFF8FD8B4),
    club = Color(0xFFF2A0C6),
    bad = Color(0xFFFF9F9A),
    bads = Color(0xFF3D2430),
    scrim = Color(0xFF06060E).copy(alpha = .66f),
)

internal val lightPalette = DccColors(
    dark = false,
    bg = Color(0xFFF5F4FA),
    sf = Color(0xFFFFFFFF),
    sf2 = Color(0xFFEAE8F4),
    ln = Color(0xFFD3D0E2),
    ink = Color(0xFF1B1A28),
    mu = Color(0xFF5B596F),
    ac = Color(0xFF5F4B9E),
    onac = Color(0xFFFFFFFF),
    acs = Color(0xFFE4DDF8),
    school = Color(0xFF1D6A99),
    work = Color(0xFF8D5407),
    personal = Color(0xFF23704D),
    club = Color(0xFFA03A6E),
    bad = Color(0xFFA8322C),
    bads = Color(0xFFFBE4E2),
    scrim = Color(0xFF1B1A28).copy(alpha = .45f),
)

val LocalDccColors = staticCompositionLocalOf { darkPalette }

private fun DccColors.scheme(): ColorScheme {
    val inverse = if (dark) lightPalette else darkPalette
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = ac, onPrimary = onac, primaryContainer = acs, onPrimaryContainer = ac,
        inversePrimary = inverse.ac,
        secondary = ac, onSecondary = onac, secondaryContainer = acs, onSecondaryContainer = ac,
        tertiary = personal, onTertiary = onac, tertiaryContainer = sf2, onTertiaryContainer = personal,
        background = bg, onBackground = ink, surface = sf, onSurface = ink,
        surfaceVariant = sf2, onSurfaceVariant = mu, surfaceTint = Color.Transparent,
        inverseSurface = inverse.sf, inverseOnSurface = inverse.ink,
        surfaceBright = sf2, surfaceDim = bg, surfaceContainerLowest = bg,
        surfaceContainerLow = sf, surfaceContainer = sf, surfaceContainerHigh = sf,
        surfaceContainerHighest = sf2, outline = ln, outlineVariant = ln,
        error = bad, onError = onac, errorContainer = bads, onErrorContainer = bad,
        scrim = scrim
    )
}

@OptIn(ExperimentalTextApi::class)
object DccType {
    private val figtree = FontFamily(*listOf(400, 500, 600, 700).map { weight ->
        Font(R.font.figtree, FontWeight(weight),
            variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
    }.toTypedArray())

    private val display = listOf(20, 22, 24, 28, 32, 72).associateWith { size ->
        FontFamily(*listOf(600, 700).map { weight ->
            Font(R.font.bricolagegrotesque, FontWeight(weight),
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(weight), FontVariation.Setting("wdth", 100f),
                    FontVariation.Setting("opsz", size.toFloat())
                ))
        }.toTypedArray())
    }

    fun fig(size: Int, height: Float?, weight: Int, tabular: Boolean = false) = TextStyle(
        fontFamily = figtree, fontSize = size.sp, fontWeight = FontWeight(weight),
        fontSynthesis = FontSynthesis.None, letterSpacing = 0.em,
        lineHeight = height?.sp ?: TextUnit.Unspecified,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        fontFeatureSettings = if (tabular) "tnum" else null
    )

    fun title(size: Int, height: Float?, weight: Int = 600, tabular: Boolean = false) =
        fig(size, height, weight, tabular).copy(fontFamily = display.getValue(size), letterSpacing = (-0.02).em)

    val tab = title(32, 35.2f)
    val sheet = title(24, 26.4f)
    val page = title(20, 28f)
    val timer = title(72, 72f, tabular = true)
    val section = fig(17, 23.8f, 700)
    val row = fig(15, 21f, 600)
    val body = fig(15, 21f, 400)
    val detail = fig(13, 18.2f, 400)
    val fieldLabel = fig(13, 18.2f, 600)
    val nav = fig(12, 16.8f, 500)
    val navSelected = fig(12, 16.8f, 700)

    internal val material = Typography(
        displayLarge = timer, displayMedium = tab, displaySmall = title(28, 30.8f),
        headlineLarge = tab, headlineMedium = sheet, headlineSmall = page,
        titleLarge = page, titleMedium = section, titleSmall = row,
        bodyLarge = body, bodyMedium = fig(14, 19.6f, 400), bodySmall = detail,
        labelLarge = row, labelMedium = fieldLabel, labelSmall = nav
    )
}

@Composable
fun DccTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("dcc-preferences", 0) }
    var preference by remember(prefs) { mutableStateOf(prefs.getString("theme", "dark") ?: "dark") }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { store, key ->
            if (key == "theme") preference = store.getString(key, "dark") ?: "dark"
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    DccTheme(preference == "dark" || (preference == "system" && isSystemInDarkTheme()), content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DccTheme(dark: Boolean, content: @Composable () -> Unit) {
    val palette = if (dark) darkPalette else lightPalette
    val window = LocalActivity.current?.window
    val view = LocalView.current
    if (window != null && !view.isInEditMode) SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(LocalDccColors provides palette, LocalTonalElevationEnabled provides false) {
        MaterialTheme(colorScheme = remember(palette) { palette.scheme() }, typography = DccType.material, content = content)
    }
}

/** Chrome rounds the ascent at CSS pixel precision. Align the native baseline
 * inside the specified line box instead of moving the entire row. */
internal fun Modifier.lineBox(style: TextStyle, baselineSp: Float, roundDown: Boolean = false) = layout { measurable, constraints ->
    val text = measurable.measure(constraints.copy(minHeight = 0))
    val first = text[FirstBaseline]
    val last = text[LastBaseline]
    val baseline = baselineSp.sp.roundToPx()
    val line = if (roundDown) style.lineHeight.toPx().toInt() else style.lineHeight.roundToPx()
    val height = constraints.constrainHeight(line + last - first)
    layout(text.width, height, mapOf(FirstBaseline to baseline, LastBaseline to baseline + last - first)) {
        text.placeRelative(0, baseline - first)
    }
}
