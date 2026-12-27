package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * The Light theme's deck: the panel under the sleeve, painted as a gradient
 * taken from the sleeve's own palette rather than the flat page colour.
 *
 * In Light theme the panel used to be the page surface at 88%, and the chrome
 * on it is [PlayerInk] — which is white unless the player decides otherwise.
 * Over a bright sleeve the two met as white on near-white. The deck answers
 * both halves of that at once: the panel carries the cover's colour and the ink
 * on it is dark, so the title, artist, lyric row, timestamps, volume row and
 * footer all read on any cover.
 *
 * [scrim] is laid over [brush] and leans white, the same way as the ink, so the
 * brightest patch of a cover cannot wash the text out.
 */
class LightDeck(
    val brush: Brush,
    val scrim: Brush,
    val ink: Color,
)

/**
 * The deck is always light, whatever the sleeve, and the ink on it always dark.
 * It used to lean on the palette's average luminance, so a dark cover gave a
 * dark panel with white ink: the light-theme player then looked like the dark
 * one on some tracks and not others, which is the bug this now rules out. The
 * cover still tints the panel, at a strength that cannot make it dark.
 */
@Composable
fun rememberLightDeck(palette: List<Color>, surface: Color): LightDeck =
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
        // The most colourful entry carries the hue; the palette's near-blacks and
        // near-whites only set its strength. The panel is light whatever the sleeve:
        // a dark cover used to drag it dark, which is how a light-theme player ended
        // up looking like the dark one on some tracks and not others.
        val dominant = colors.maxByOrNull { c ->
            maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)
        } ?: surface
        // Kept clearly tinted rather than washed to near-white: at 0.88/0.55
        // towards white plus a white scrim, the panel read as blank paper
        // under the sleeve and the grey chrome vanished into it.
        val top = lerp(lerp(dominant, Color.White, 0.78f), surface, 0.12f)
        val bottom = lerp(top, Color.White, 0.30f)
        LightDeck(
            brush = Brush.verticalGradient(listOf(top, bottom)),
            scrim = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.02f), Color.White.copy(alpha = 0.14f)),
            ),
            ink = Color(0xFF111111),
        )
    }
