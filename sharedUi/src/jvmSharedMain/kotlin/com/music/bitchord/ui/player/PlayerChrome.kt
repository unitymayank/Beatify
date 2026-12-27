package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSupported
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance

/**
 * Whether the player's glyphs and secondary text are blended into the backdrop
 * rather than laid over it. Off wherever it isn't provided, and while a music
 * video fills the landscape player: the video is free to go bright under the controls.
 */
internal val LocalPlayerChrome = compositionLocalOf { false }

/**
 * Whether the boosted chrome (the bottom row, the bars, the timestamps) is
 * dodged a touch less: over the mesh backdrops, which are already lit with
 * the cover's own colours, the full boost read as too bright. The blurred
 * cover and a Spotify Canvas, darker under the controls, keep it whole.
 */
internal val LocalChromeSoftened = compositionLocalOf { false }

/**
 * How strong a control's "full" white is while the blend is on. Solid white comes
 * out of [additiveChrome] as solid white, with none of the backdrop in it.
 */
internal const val CHROME_FULL_ALPHA = 0.92f

/** How far below its plain strength blended content is drawn, so more of the backdrop comes through. */
private const val CHROME_ALPHA_DROP = 0.15f

/** White at [alpha], or that less [CHROME_ALPHA_DROP] while the blend is on. */
@Composable
@ReadOnlyComposable
internal fun chromeWhite(alpha: Float): Color {
    // A dark ink means the panel under it is light, and the blend below assumes a
    // dark backdrop: the drop it takes there would only thin the text further.
    val ink = PlayerInk.c
    return ink.copy(
        alpha = when {
            LocalPlayerChrome.current && ink.luminance() > 0.5f -> alpha - CHROME_ALPHA_DROP
            // Secondary dark ink at the white-ink alphas (0.5-0.55) fell under
            // readable contrast on the light deck; floor it there.
            ink.luminance() <= 0.5f -> alpha.coerceAtLeast(0.72f)
            else -> alpha
        },
    )
}

/**
 * What [vibrantChrome] content is drawn in: a neutral ink, so the hue is all the backdrop's.
 * Its grey sets the dodge's gain, 1 / (1 - grey): 0x99 is about 2.5x. At 0xB4 (3.4x) an
 * already bright or saturated patch of artwork clipped to a flat, loud colour.
 */
internal val VibrantChromeInk = Color(0xFF999999).copy(alpha = 1f - CHROME_ALPHA_DROP)

/**
 * Dodge multiplies, and nothing times black is still black. Laid under the dodge
 * so a glyph on a pure black backdrop is lifted with it rather than vanishing.
 */
private const val VIBRANT_CHROME_FLOOR = 0.12f

/**
 * Adds the content onto the backdrop, so the artwork's colour comes through the
 * glyph as a tinted white instead of the glyph covering it.
 *
 * The blend only reaches what is drawn in the same layer, so this goes outside
 * anything that fades or masks its content in a layer of its own. Solid white
 * stays solid white under it: the effect is in content drawn below full strength.
 */
fun Modifier.additiveChrome(enabled: Boolean): Modifier =
    // Adding a dark ink onto a light panel only lifts it towards the panel's own
    // white, so the blend stays off wherever the ink is dark.
    if (!enabled || PlayerInk.c.luminance() <= 0.5f) {
        this
    } else {
        drawWithCache {
            val layer = obtainGraphicsLayer().apply { blendMode = BlendMode.Plus }
            onDrawWithContent {
                layer.record { this@onDrawWithContent.drawContent() }
                drawLayer(layer)
            }
        }
    }

/**
 * Colour-dodges content drawn in [VibrantChromeInk], about 2.5x the backdrop, so
 * the artwork's colour comes back brighter and more saturated rather than paler.
 * Where the platform has no dodge the ink is added instead, as [additiveChrome].
 */
internal fun Modifier.vibrantChrome(enabled: Boolean): Modifier =
    // Dodge brightens towards white, so on the light deck it erased the grey
    // chrome ink entirely — seek dots, timestamps, speakers and the bottom
    // row all dodged to the panel's own near-white. Dark ink means a light
    // panel: draw plainly there, as [additiveChrome] already does.
    if (!enabled || PlayerInk.c.luminance() <= 0.5f) {
        this
    } else if (!BlendMode.ColorDodge.isSupported()) {
        additiveChrome(enabled)
    } else {
        drawWithCache {
            val floor = obtainGraphicsLayer().apply {
                blendMode = BlendMode.Plus
                alpha = VIBRANT_CHROME_FLOOR
            }
            val dodge = obtainGraphicsLayer().apply { blendMode = BlendMode.ColorDodge }
            onDrawWithContent {
                floor.record { this@onDrawWithContent.drawContent() }
                dodge.record { this@onDrawWithContent.drawContent() }
                drawLayer(floor)
                drawLayer(dodge)
            }
        }
    }
