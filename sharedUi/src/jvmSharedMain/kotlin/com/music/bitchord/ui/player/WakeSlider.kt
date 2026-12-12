package com.music.bitchord.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The wake slider: a range with no thumb, a row of thin bars, solid up to the
 * value and faint after it. Drag anywhere along it. Drag slowly and the bars
 * simply fill; drag fast and every bar the value sweeps past springs up,
 * taller the faster you went, and settles back — a wake left behind the hand.
 *
 * Each bar holds a little energy: when the value crosses a bar, that bar takes
 * energy from the speed of the drag. Every frame all of it decays at the same
 * rate, so the bars crossed longest ago have fallen furthest: the tallest ones
 * are always at the hand and the run tails off behind it. That falloff IS the
 * wake; nothing draws it.
 */
@Composable
fun WakeSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    /** How many bars make the track. */
    bars: Int = 36,
    /** How high the wake rises, 0..100. */
    wake: Float = 60f,
    restHeight: Dp = 20.dp,
    activeColor: Color = Color.White,
    inactiveColor: Color = Color.White.copy(alpha = 0.35f),
) {
    val n = bars.coerceIn(12, 64)
    val barWidth = 3.dp

    // One little energy store per bar; written every frame while any is live.
    val energy = remember(n) { FloatArray(n) }
    var frame by remember(n) { mutableIntStateOf(0) } // ticks the bars to redraw
    var dragging by remember { mutableStateOf(false) }
    var trackWidth by remember { mutableFloatStateOf(1f) }
    val currentValue by rememberUpdatedState(value)

    // The loop runs only while some bar still has energy, or a finger is down.
    val live = dragging || energy.any { it > 0f }
    LaunchedEffect(live, n) {
        if (!live) return@LaunchedEffect
        var prev = 0L
        while (true) {
            withFrameNanos { now ->
                if (prev == 0L) prev = now
                val dt = ((now - prev) / 1_000_000_000f).coerceAtMost(0.05f)
                prev = now
                val fall = exp(-dt * 6.5f)
                for (i in 0 until n) {
                    energy[i] *= fall
                    if (energy[i] < 0.002f) energy[i] = 0f
                }
                frame++
            }
            if (!dragging && energy.all { it == 0f }) break
        }
    }

    Box(
        modifier
            .height(restHeight * 2.6f)
            .pointerInput(n) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    dragging = true
                    var lastX = down.position.x
                    var lastT = System.nanoTime()
                    var speed = 0f
                    fun move(x: Float, sp: Float) {
                        val f = (x / trackWidth).coerceIn(0f, 1f)
                        val from = (currentValue * (n - 1)).roundToInt()
                        val to = (f * (n - 1)).roundToInt()
                        // How hard: the drag's speed in px per second, through a
                        // curve that saturates, scaled by the knob.
                        val push = (1f - exp(-sp / 900f)) * (wake / 60f)
                        val lo = min(from, to)
                        val hi = max(from, to)
                        for (i in lo..hi) energy[i] = max(energy[i], push)
                        onValueChange(f)
                        frame++
                    }
                    move(down.position.x, 0f)
                    var finished = false
                    while (!finished) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.first()
                        if (change.pressed) {
                            val now = System.nanoTime()
                            val dt = ((now - lastT) / 1_000_000_000f).coerceAtLeast(0.008f)
                            // Smoothed so one jittery frame cannot fake a fling.
                            val v = abs(change.position.x - lastX) / dt
                            speed = speed * 0.5f + v * 0.5f
                            lastX = change.position.x
                            lastT = now
                            if (change.positionChange().x != 0f || change.previousPressed.not()) {
                                move(change.position.x, speed)
                            }
                            change.consume()
                        } else {
                            finished = true
                        }
                    }
                    dragging = false
                    onValueChangeFinished?.invoke()
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            // Spread across the whole slot, not a fixed run at its start: the
            // bars are the track, and a 248dp run left-aligned in a wider slot
            // put the bar's centre to the left of everything under it.
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .onSizeChanged { trackWidth = it.width.toFloat().coerceAtLeast(1f) },
        ) {
            @Suppress("UNUSED_EXPRESSION") frame // the bars redraw on the loop's tick
            val lit = (currentValue.coerceIn(0f, 1f) * (n - 1)).roundToInt()
            for (i in 0 until n) {
                val e = energy[i]
                Box(
                    Modifier
                        .width(barWidth)
                        .height(restHeight)
                        .graphicsLayer {
                            scaleY = 1f + e * 1.6f
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        }
                        .background(if (currentValue > 0f && i <= lit) activeColor else inactiveColor),
                )
            }
        }
    }
}
