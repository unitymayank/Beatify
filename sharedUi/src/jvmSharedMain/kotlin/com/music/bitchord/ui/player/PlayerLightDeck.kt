package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * The Light theme player's wash: white laid over the blurred album cover,
 * deepening towards the controls.
 *
 * There is no pale panel any more. The artwork fills the top clear and
 * feathers into its own blurred continuation below — the same backdrop the
 * dark theme uses, lightened instead of darkened, so the two themes stay
 * plainly different and the cover's colours carry the whole screen.
 *
 * The alphas are the contrast budget for the dark ink ([PlayerInk] near-black)
 * on the worst cover there is, a black one: at the title's height the wash is
 * about 0.62, which lifts black to a mid grey the title clears at better
 * than 6.5:1 and secondary text at better than 4.2:1; at the foot it is
 * 0.78, better than 11:1 for the title. A coloured cover
 * only gets lighter from there. At the top the wash is 0.12, so the blurred
 * cover still reads as the cover where the clear artwork feathers into it.
 */
@Composable
fun rememberLightBlurWash(): Brush = remember {
    Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.12f),
        0.35f to Color.White.copy(alpha = 0.45f),
        0.60f to Color.White.copy(alpha = 0.66f),
        1f to Color.White.copy(alpha = 0.78f),
    )
}
