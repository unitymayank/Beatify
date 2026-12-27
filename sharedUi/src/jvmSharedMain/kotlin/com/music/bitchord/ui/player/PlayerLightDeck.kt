package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * The Light theme player's shade over the blurred album cover.
 *
 * Blur itself is upstream BitChord's (GPL-3.0, see NOTICE-BEATIFY.md):
 * [rememberFullArtworkBlurImage] decodes a 128px copy and box-blurs it
 * three passes off the main thread, and [FullArtworkBlurBackdrop] draws it
 * full-screen. Beatify already carried that function unchanged; what made
 * the light player look washed out was a white wash laid over it.
 *
 * So for a normal cover this now copies upstream's own shade verbatim —
 * `FullArtworkScrim` in BitChord's ArtworkMeshBackdrop.kt: black deepening
 * 0.34 to 0.48 to 0.64 towards the controls, under white ink. That is the
 * full-blur look of the dark player, in light mode too, at Mayank's
 * request. White ink contrast: black cover 21:1, saturated red 11.1:1 at
 * the top to 16.5:1 at the foot, blue similar.
 *
 * Only a genuinely bright sleeve (white/yellow, where white ink would
 * vanish — 2.4:1 at the top) keeps a white wash under dark ink.
 */
@Composable
fun rememberLightBlurWash(brightCover: Boolean): Brush = remember(brightCover) {
    if (brightCover) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.08f),
            0.35f to Color.White.copy(alpha = 0.30f),
            0.60f to Color.White.copy(alpha = 0.45f),
            1f to Color.White.copy(alpha = 0.58f),
        )
    } else {
        // Upstream BitChord FullArtworkScrim, copied as-is.
        Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.34f),
            0.55f to Color.Black.copy(alpha = 0.48f),
            1f to Color.Black.copy(alpha = 0.64f),
        )
    }
}
