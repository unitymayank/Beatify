package com.music.bitchord.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppFont
import com.music.bitchord.data.settings.AppSkin

// Apple Music's signature red. No longer the primary accent, but kept for the
// spots (Replay's rank badge) that want that specific red regardless of theme.
val AccentRed = Color(0xFFFA2D48)

private val DarkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF0D0D0F),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF8E8E93),
    outline = Color(0xFF2C2C2E),
)

private val LightColors = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color(0xFFF7F7F9),
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFF2F2F7),
    onSurfaceVariant = Color(0xFF6E6E73),
    outline = Color(0xFFE5E5EA),
)

// Beatify glass palette: Nothing-style: black, flat surfaces, red accent.
val BeatifyPurple = Color(0xFFD71921)
val BeatifyDeepBlue = Color(0xFF000000)

private val GlassColors = darkColorScheme(
    primary = Color(0xFFFFFFFF), onPrimary = Color(0xFF000000),
    primaryContainer = Color(0x33FFFFFF), onPrimaryContainer = Color.White,
    secondary = Color(0xFFFFFFFF), onSecondary = Color.Black,
    secondaryContainer = Color(0x29FFFFFF), onSecondaryContainer = Color.White,
    tertiary = Color(0xFFFF2D2D), onTertiary = Color.White,
    tertiaryContainer = Color(0x33FF2D2D), onTertiaryContainer = Color.White,
    error = Color(0xFFFF2D2D),
    background = Color(0xFF000000), onBackground = Color.White,
    surface = Color(0xFF000000), onSurface = Color.White,
    surfaceVariant = Color(0x24FFFFFF), onSurfaceVariant = Color(0xB3FFFFFF),
    surfaceContainer = Color(0x14FFFFFF), surfaceContainerHigh = Color(0x24FFFFFF),
    surfaceContainerHighest = Color(0x2EFFFFFF), surfaceContainerLow = Color(0x0FFFFFFF),
    outline = Color(0x38FFFFFF), outlineVariant = Color(0x1FFFFFFF),
)

/**
 * SF Pro Display, the face Apple Music itself is set in, drawn one weight
 * lighter than it is asked for.
 *
 * Measured against Apple Music's own screens, every weight here came out a
 * cut heavier than the same text there: its titles are Semibold where these
 * asked for Bold, its metadata Medium where these asked for Semibold. The
 * shift is made once, in the family, so it reaches the type scale and every
 * weight set in place alike and keeps the steps between them: Heavy draws
 * Bold, Bold draws Semibold, Semibold draws Medium, Medium draws Regular.
 * Regular stays Regular — no lighter cut is bundled, and Apple's body text is
 * Regular too. A FontWeight in this app therefore names the step it sits at in
 * the scale, not the cut it draws.
 *
 * Compose synthesises nothing, so a weight outside these falls back to the
 * nearest one listed.
 */
val SFProDisplay = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_regular, FontWeight.W500),
    Font(R.font.sf_pro_display_medium, FontWeight.W600),
    Font(R.font.sf_pro_display_semibold, FontWeight.W700),
    Font(R.font.sf_pro_display_bold, FontWeight.W800),
)

/*
 * Letter spacing measured off Apple Music's own screens: the spacing the
 * bundled Display cut needs, at the weight it draws, to set a line to the
 * width Apple sets it. Apple sets text under 20pt in SF Pro Text, which is
 * spaced looser than Display, so the small sizes open up — about +0.25 to
 * +0.4 at 12 to 14 — and the spacing closes as the size grows, to just under
 * nothing for semibold titles at 18 to 24. The large titles had nothing to
 * measure against and follow the same trend.
 */
private val BitChordTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.05.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.25.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.3.sp),
).withFamily(SFProDisplay)

/**
 * SF Pro Display as the app first shipped it, before [SFProDisplay] moved every
 * weight a cut lighter: each weight draws its own cut, Heavy included. Kept for
 * [AppFont.LEGACY].
 */
val SFProDisplayLegacy = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_medium, FontWeight.W500),
    Font(R.font.sf_pro_display_semibold, FontWeight.W600),
    Font(R.font.sf_pro_display_bold, FontWeight.W700),
    Font(R.font.sf_pro_display_heavy, FontWeight.W800),
)

/** The pickable faces, one family each; [AppFont] names them. */
val InstrumentSans = FontFamily(Font(R.font.instrument_sans, FontWeight.W400), Font(R.font.instrument_sans, FontWeight.W700))
val SpaceGrotesk = FontFamily(Font(R.font.space_grotesk, FontWeight.W400), Font(R.font.space_grotesk, FontWeight.W700))
val SpaceMono = FontFamily(Font(R.font.space_mono_regular, FontWeight.W400))
val Doto = FontFamily(Font(R.font.doto, FontWeight.W400))
val Poppins = FontFamily(Font(R.font.poppins_regular, FontWeight.W400), Font(R.font.poppins_bold, FontWeight.W700))
val PtSerif = FontFamily(Font(R.font.pt_serif_regular, FontWeight.W400), Font(R.font.pt_serif_bold, FontWeight.W700))
val Oswald = FontFamily(Font(R.font.oswald, FontWeight.W400), Font(R.font.oswald, FontWeight.W700))
val BebasNeue = FontFamily(Font(R.font.bebas_neue, FontWeight.W400))
val BbhBartle = FontFamily(Font(R.font.bbh_bartle, FontWeight.W400))

/**
 * The family a picked [AppFont] draws with; null for the two cuts with their
 * own typography ([AppFont.DEFAULT]'s mix and [AppFont.LEGACY]).
 */
fun appFontFamily(font: AppFont): FontFamily? = when (font) {
    AppFont.DEFAULT, AppFont.LEGACY -> null
    AppFont.INSTRUMENT -> InstrumentSans
    AppFont.GROTESK -> SpaceGrotesk
    AppFont.MONO -> SpaceMono
    AppFont.DOTO -> Doto
    AppFont.POPPINS -> Poppins
    AppFont.SERIF -> PtSerif
    AppFont.CONDENSED -> Oswald
    AppFont.DISPLAY -> BebasNeue
    AppFont.BARTLE -> BbhBartle
}

// Heavy, tight typography — the original scale [AppFont.LEGACY] restores.
private val LegacyTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.2).sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).withFamily(SFProDisplayLegacy)

/** Applies [family] to every style in the scale, so nothing is left on Roboto. */
private fun Typography.withFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

@Composable
fun BitChordTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    font: AppFont = AppFont.DEFAULT,
    skin: AppSkin = AppSkin.BEATIFY,
    classic: Boolean = true,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = when (skin) {
            AppSkin.PIXEL_EXPERIENCE -> if (darkTheme) PixelDarkColors else PixelLightColors
            AppSkin.BEATIFY -> if (darkTheme) GlassColors else GlassLightColors
        },
        shapes = if (false) androidx.compose.material3.Shapes() else androidx.compose.material3.Shapes(
            extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            small = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            medium = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
            large = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
            extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(40.dp)),
        typography = when {
            skin == AppSkin.PIXEL_EXPERIENCE -> Typography()
            font == AppFont.LEGACY -> LegacyTypography
            font == AppFont.DEFAULT -> nothingTypography(BitChordTypography)
            else -> BitChordTypography.withFamily(appFontFamily(font)!!)
        },
        content = content,
    )
}

/**
 * Draws the status and navigation bar glyphs dark or light.
 *
 * `enableEdgeToEdge()` decides this from the *system* dark-mode setting, which
 * is the wrong input the moment the in-app theme disagrees with it: Light theme
 * on a phone in dark mode left white icons on a white bar, invisible. The bars
 * have to follow the content the app is actually painting. The player supplies
 * its own stable light-icon value and paints contrast behind it; every other
 * surface follows the theme. Hence a parameter rather than reading it here.
 */
@Composable
fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}

private val GlassLightColors = lightColorScheme(
    primary = Color(0xFF0A0A0A), onPrimary = Color.White,
    primaryContainer = Color(0x1A000000), onPrimaryContainer = Color(0xFF0A0A0A),
    secondary = Color(0xFF0A0A0A), onSecondary = Color.White,
    secondaryContainer = Color(0x14000000), onSecondaryContainer = Color(0xFF0A0A0A),
    tertiary = Color(0xFFFF2D2D), onTertiary = Color.White,
    error = Color(0xFFD71921),
    background = Color(0xFFF2F2F0), onBackground = Color(0xFF0A0A0A),
    surface = Color(0xFFF2F2F0), onSurface = Color(0xFF0A0A0A),
    surfaceVariant = Color(0x14000000), onSurfaceVariant = Color(0x8C000000),
    surfaceContainer = Color(0x8CFFFFFF), surfaceContainerHigh = Color(0xB3FFFFFF),
    surfaceContainerHighest = Color(0xCCFFFFFF), surfaceContainerLow = Color(0x66FFFFFF),
    outline = Color(0x1A000000), outlineVariant = Color(0x14000000),
)
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun nothingTypography(t: Typography): Typography {
    fun fam(res: Int, vararg w: Int) = FontFamily(w.map { wt ->
        androidx.compose.ui.text.font.Font(
            res, androidx.compose.ui.text.font.FontWeight(wt),
            variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
                androidx.compose.ui.text.font.FontVariation.weight(wt)))
    })
    val grotesk = fam(R.font.space_grotesk, 400, 500, 600, 700)
    val sans = fam(R.font.instrument_sans, 400, 500, 600, 700)
    val mono = FontFamily(androidx.compose.ui.text.font.Font(R.font.space_mono_regular))
    fun androidx.compose.ui.text.TextStyle.g() = copy(fontFamily = grotesk, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    fun androidx.compose.ui.text.TextStyle.b() = copy(fontFamily = sans)
    fun androidx.compose.ui.text.TextStyle.m() = copy(fontFamily = mono, letterSpacing = 1.2.sp)
    return t.copy(
        displayLarge = t.displayLarge.g(), displayMedium = t.displayMedium.g(), displaySmall = t.displaySmall.g(),
        headlineLarge = t.headlineLarge.g(), headlineMedium = t.headlineMedium.g(), headlineSmall = t.headlineSmall.g(),
        titleLarge = t.titleLarge.g(), titleMedium = t.titleMedium.b(), titleSmall = t.titleSmall.b(),
        bodyLarge = t.bodyLarge.b(), bodyMedium = t.bodyMedium.b(), bodySmall = t.bodySmall.b(),
        labelLarge = t.labelLarge.b(), labelMedium = t.labelMedium.m(), labelSmall = t.labelSmall.m(),
    )
}


// Stock Pixel look: Google blue accents on Material 3 surfaces, Roboto type.
private val PixelLightColors = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF5F6368),
    background = Color.White,
    onBackground = Color(0xFF1F1F1F),
    surface = Color.White,
    onSurface = Color(0xFF1F1F1F),
    surfaceVariant = Color(0xFFE1E3E1),
    onSurfaceVariant = Color(0xFF444746),
    outline = Color(0xFF747775),
)

private val PixelDarkColors = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0B50A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFFBDC1C6),
    background = Color(0xFF131314),
    onBackground = Color(0xFFE3E3E3),
    surface = Color(0xFF131314),
    onSurface = Color(0xFFE3E3E3),
    surfaceVariant = Color(0xFF444746),
    onSurfaceVariant = Color(0xFFC4C7C5),
    outline = Color(0xFF8E918F),
)
