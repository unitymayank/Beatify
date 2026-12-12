package com.music.bitchord.ui.tv.player

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

/**
 * What the remote is actually sending, in the corner of the now-playing screen.
 *
 * While the hold-OK bug is open this is the only honest witness: the menu's
 * open flag and the last few key events as down/up, keycode and repeat count.
 * Photographable off a TV. Remove it once the bug is confirmed fixed.
 */
@Composable
fun TvKeyReadout(
    menuOpen: Boolean,
    lines: List<String>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = "menu ${if (menuOpen) "open" else "closed"}",
            color = Color(0x99FFFFFF),
            fontSize = 10.sp,
        )
        lines.forEach { line ->
            Text(
                text = line,
                color = Color(0x99FFFFFF),
                fontSize = 10.sp,
            )
        }
    }
}
