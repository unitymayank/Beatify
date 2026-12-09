package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * The Light theme's deck: the panel under the sleeve, painted as a gradient
 * taken from the sleeve's own palette rather than the flat page colour.
 *
 * In Light theme the panel used to be the page surface at 88%, and the chrome
 * on it is [PlayerInk] — which is white unless the player decides otherwise.
 * Over a bright sleeve the two met as white on near-white. The deck answers
 * both halves of that at once: the panel carries the cover's colour, and [ink]
 * is chosen from the gradient's own luminance, so the title, artist, lyric row,
 * timestamps, volume row and footer all read on any cover.
 *
 * [scrim] is laid over [brush] and always leans the same way as the ink — white
 * under dark ink, black under white ink — so the brightest patch of a cover
 * cannot wash the text out.
 */
internal class LightDeck(
    val brush: Brush,
    val scrim: Brush,
    val ink: Color,
)

/**
 * The palette's own average luminance decides which way the deck leans: a pale
 * sleeve keeps a pale panel with dark ink, anything darker gets a dark panel
 * with white ink. Both are the cover's colours, just pushed to the end where
 * text is legible.
 */
@Composable
internal fun rememberLightDeck(palette: List<Color>, surface: Color): LightDeck =
    remember(palette, surface) {
        val colors = palette.filter { it.alpha > 0f }
        // No palette at all: no artwork, or the extraction failed. The panel is still
        // a panel - a neutral light one, a shade under the page - and the ink on it is
        // dark. White ink on a light panel is the bug this replaces.
        if (colors.isEmpty()) {
            val top = lerp(surface, Color(0xFF8E9298), 0.22f)
            val bottom = lerp(top, surface, 0.35f)
            return@remember LightDeck(
                brush = Brush.verticalGradient(listOf(top, bottom)),
                scrim = Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.02f), Color.Black.copy(alpha = 0.10f)),
                ),
                ink = Color(0xFF111111),
            )
        }
        val average = colors.map { it.luminance() }.average().toFloat()
        val light = average >= 0.5f
        // The most colourful entry carries the hue; the palette's near-blacks and
        // near-whites only set the average above.
        val dominant = colors.maxByOrNull { c ->
            maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)
        } ?: surface
        val top = if (light) {
            lerp(lerp(dominant, Color.White, 0.62f), surface, 0.18f)
        } else {
            lerp(lerp(dominant, Color.Black, 0.55f), surface, 0.06f)
        }
        val bottom = if (light) lerp(top, Color.White, 0.5f) else lerp(top, Color.Black, 0.4f)
        LightDeck(
            brush = Brush.verticalGradient(listOf(top, bottom)),
            scrim = Brush.verticalGradient(
                if (light) {
                    listOf(Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.34f))
                } else {
                    listOf(Color.Black.copy(alpha = 0.10f), Color.Black.copy(alpha = 0.42f))
                },
            ),
            ink = if (light) Color(0xFF111111) else Color.White,
        )
    }
