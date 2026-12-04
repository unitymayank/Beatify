package com.music.bitchord.ui.player
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

fun DrawScope.drawBeatifyDotRing(progress: Float) {
    val n = 96
    val inset = size.minDimension * 0.04f
    val s = size.minDimension - 2f * inset
    val rad = size.minDimension * 0.0065f
    val cur = (progress * n).toInt().coerceIn(0, n - 1)
    drawRect(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color.Transparent, Color(0xFFFF2D2D).copy(alpha = 0.18f)), center, size.maxDimension * 0.72f))
    for (i in 0 until n) {
        val d = i / n.toFloat() * 4f * s
        val side = (d / s).toInt().coerceIn(0, 3)
        val r = d - side * s
        val p = when (side) {
            0 -> Offset(inset + r, inset)
            1 -> Offset(inset + s, inset + r)
            2 -> Offset(inset + s - r, inset + s)
            else -> Offset(inset, inset + s - r)
        }
        if (i == cur) drawCircle(Color(0xFFFF2D2D), rad * 2.1f, p)
        else if (i < cur) drawCircle(Color.White.copy(alpha = 0.92f), rad, p)
        else drawCircle(Color.White.copy(alpha = 0.3f), rad, p)
    }
}
