package com.music.bitchord.ui.player

import androidx.compose.ui.graphics.Color

/** Ink for the player chrome. White on dark; near-black when the app is in Light theme (non full-art). */
internal object PlayerInk {
    var c: Color = Color.White
}

/** Set from the Now Playing screen so the timeline head can pulse only while music plays. */
internal object HeartPulse {
    var playing: Boolean = false
}
