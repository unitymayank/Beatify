package com.music.bitchord.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/** App-wide dot look. Set from AppSettings. */
object DotStyle {
    var square by mutableStateOf(false)
    var grain by mutableStateOf(false)
}

fun DrawScope.drawDot(color: Color, radius: Float, center: Offset) {
    if (DotStyle.square) {
        drawRect(color, Offset(center.x - radius, center.y - radius), Size(radius * 2f, radius * 2f))
    } else {
        drawCircle(color, radius, center)
    }
}

/** Light film grain over the whole app. Draws nothing when off. */
@Composable
fun GrainOverlay() {
    if (!DotStyle.grain) return
    Canvas(Modifier.fillMaxSize()) {
        val rnd = kotlin.random.Random(7)
        val n = (size.width * size.height / 260f).toInt().coerceIn(500, 9000)
        for (i in 0 until n) {
            val x = rnd.nextFloat() * size.width
            val y = rnd.nextFloat() * size.height
            val c = if (i % 2 == 0) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.07f)
            drawRect(c, Offset(x, y), Size(1.6f, 1.6f))
        }
    }
}
