package com.music.bitchord.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * Ink for the player chrome. White on dark; near-black when the app is in
 * Light theme (non full-art). Snapshot state: a plain var left readers that
 * were skipped at recomposition — the title, half the chrome — showing the
 * previous theme's ink, which is how Light mode shipped white on white.
 */
internal object PlayerInk {
    var c by mutableStateOf(Color.White)
}

/** Set from the Now Playing screen so the timeline head can pulse only while music plays. */
internal object HeartPulse {
    var playing: Boolean = false
}
