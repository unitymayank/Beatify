package com.music.bitchord.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.lyrics.LyricLine
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Constellation lyrics: the sideways full screen as a night sky over the
 * sleeve. Every word of the line is a star in it, the one being sung the
 * largest and warm gold, the rest small and muted around it, and a quiet
 * constellation of its own drifting behind.
 *
 * Built to be cheap: the sky is generated once per track from a seed and never
 * again, the words of a line are measured and placed when the line changes,
 * and the frame loop only advances one float and draws. The lyrics clock is
 * read inside the draw, so a frame costs a draw and not a recomposition.
 */
@Composable
internal fun ConstellationLyrics(
    lines: List<LyricLine>,
    trackKey: Any,
    playhead: LyricPlayhead,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val words = remember(lines) { constellationWords(lines) }
    val clock = rememberLyricClock(trackKey, playhead, isPlaying)

    // The word being sung: the last one whose stamp has passed. Derived, so a
    // frame inside one word reads the clock without recomposing anything.
    val active by remember(words) {
        derivedStateOf { activeWordAt(words, clock.longValue) }
    }

    // One float for the drift, advanced on the frame callback, and a smoothed
    // frame time that decides how much of the sky the device can afford.
    val drift = remember(trackKey) { mutableFloatStateOf(0f) }
    val frameMs = remember(trackKey) { mutableFloatStateOf(16f) }
    LaunchedEffect(trackKey, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val ms = (now - last) / 1_000_000f
                    drift.floatValue += ms / 1000f
                    frameMs.floatValue += (ms - frameMs.floatValue) * 0.05f
                    ConstellationStats.frameMs = frameMs.floatValue
                    ConstellationStats.record(ms)
                }
                last = now
            }
        }
    }
    // Whole tiers only, so a wobble in the frame time does not repaint the
    // screen: full, then particles and the extra glow off, then a thinner sky.
    val tier by remember(trackKey) {
        derivedStateOf {
            when {
                frameMs.floatValue > 26f -> 2
                frameMs.floatValue > 19f -> 1
                else -> 0
            }
        }
    }

    // The tier is read below to draw at it, so a change repaints; the counter
    // only has to know it for the log and the debug readout.
    SideEffect { ConstellationStats.tier = tier }

    // One line on entry and one on exit, under a fixed tag: enough to read a
    // session on a real phone back out of the log without any on-screen
    // furniture in a release build.
    DisposableEffect(trackKey) {
        ConstellationStats.reset()
        playerLog(ConstellationTag, "open seed=${trackKey.hashCode()}")
        onDispose {
            val avg = (ConstellationStats.averageMs * 10f).roundToInt() / 10f
            val worst = (ConstellationStats.worstMs * 10f).roundToInt() / 10f
            playerLog(
                ConstellationTag,
                "close frames=${ConstellationStats.frames} avgMs=$avg worstMs=$worst tier=${ConstellationStats.tier}",
            )
        }
    }

    val debug = isDebugBuild()
    Box(modifier = modifier) {
        ConstellationStage(
            words = words,
            active = active,
            position = { clock.longValue },
            drift = { drift.floatValue },
            seed = trackKey.hashCode(),
            tier = tier,
            modifier = Modifier.fillMaxSize(),
        )
        // Debug builds only, for the first few seconds after the screen opens:
        // the number a phone needs to be judged by, then out of the way.
        if (debug) {
            ConstellationDebugBadge(
                modifier = Modifier.align(Alignment.TopStart).padding(16.dp),
            )
        }
    }
}

/**
 * The frame time and the tier being drawn, for the first five seconds, then a
 * second of fade. It keeps to itself: it reads the stats rather than being
 * handed them, so the readout repaints and the sky does not.
 */
@Composable
private fun ConstellationDebugBadge(modifier: Modifier = Modifier) {
    var label by remember { mutableStateOf("") }
    var alpha by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        var lastLabel = 0L
        while (true) {
            val now = withFrameNanos { it }
            val elapsed = (now - start) / 1_000_000_000f
            if (now - lastLabel > 200_000_000L) {
                lastLabel = now
                label = "${ConstellationStats.frameMs.roundToInt()} ms  tier ${ConstellationStats.tier}"
            }
            alpha = if (elapsed < 5f) 1f else (1f - (elapsed - 5f)).coerceAtLeast(0f)
            if (elapsed > 6f) break
        }
    }
    if (alpha > 0f) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.78f * alpha),
            fontSize = 11.sp,
            modifier = modifier,
        )
    }
}

/**
 * The stage itself: the sky, the words of the line and the word being sung,
 * drawn from what it is given rather than from a clock. [ConstellationLyrics]
 * supplies the clock, the drift and the tier; a render test supplies stills.
 */
@Composable
internal fun ConstellationStage(
    words: List<ConstellationWord>,
    active: Int,
    position: () -> Long,
    drift: () -> Float,
    seed: Int,
    tier: Int = 0,
    modifier: Modifier = Modifier,
) {
    val sky = remember(seed) { ConstellationSky(seed) }
    val current = words.getOrNull(active)
    val line = remember(current, words) {
        current?.let { word -> words.filter { it.line == word.line } }
    }
    val activeInLine = remember(line, current) {
        line.orEmpty().indexOfFirst { it === current }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val face = LyricsFontStyle.family ?: FontFamily.Default
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val pxToSp = 1f / (density.density * density.fontScale)

        val activePx = h * 0.115f
        val quietPx = h * 0.036f
        val activeStyle = remember(face, activePx, pxToSp) {
            TextStyle(
                fontFamily = face,
                fontWeight = FontWeight.SemiBold,
                fontSize = (activePx * pxToSp).sp,
                color = ConstellationGold,
            )
        }
        val quietStyle = remember(face, quietPx, pxToSp) {
            TextStyle(
                fontFamily = face,
                fontWeight = FontWeight.Medium,
                fontSize = (quietPx * pxToSp).sp,
                color = ConstellationQuiet,
            )
        }
        // Measured once per line, not per frame: drawText takes the result.
        val activeLayout: TextLayoutResult? = remember(current, activeStyle) {
            current?.let { measurer.measure(it.text, activeStyle, maxLines = 1) }
        }
        val quietLayouts: List<TextLayoutResult> = remember(line, quietStyle) {
            line.orEmpty().map { measurer.measure(it.text, quietStyle, maxLines = 1) }
        }
        // Where each word of the line sits, relative to the sung word, as flat
        // pairs in one array: no allocation while drawing.
        val anchors = remember(line, activeInLine, sky) {
            FloatArray(line.orEmpty().size * 2).also { out ->
                line.orEmpty().forEachIndexed { index, word ->
                    val anchor = sky.anchorFor(word, index, activeInLine)
                    out[index * 2] = anchor.first
                    out[index * 2 + 1] = anchor.second
                }
            }
        }
        val glow = remember(activePx) {
            // A bloom, not a disc: the falloff has to reach zero well before the
            // edge or the halo reads as a circle laid over the sleeve.
            Brush.radialGradient(
                0f to ConstellationGold.copy(alpha = 0.15f),
                0.3f to ConstellationGold.copy(alpha = 0.055f),
                0.65f to ConstellationGold.copy(alpha = 0.015f),
                1f to Color.Transparent,
            )
        }
        // The wider warmth the sung word throws into the scene, so the light
        // reads as coming from the word rather than from a disc behind it. It
        // is the only local wash: a second, darker elliptical dim behind the
        // word drew a visible rectangle of its own, so it is gone.
        val bloom = remember(activePx) {
            Brush.radialGradient(
                0f to ConstellationGold.copy(alpha = 0.14f),
                0.35f to ConstellationGold.copy(alpha = 0.06f),
                0.7f to ConstellationGold.copy(alpha = 0.018f),
                1f to Color.Transparent,
            )
        }
        val edge = w * 0.025f
        // Where the scattered words end up, kept between frames: the separation
        // pass needs every position before anything is drawn, and this keeps the
        // draw itself free of allocation.
        val quietCount = line?.size ?: 0
        val quietX = remember(quietCount) { FloatArray(quietCount) }
        val quietY = remember(quietCount) { FloatArray(quietCount) }
        val quietHalfW = remember(quietCount) { FloatArray(quietCount) }
        val quietHalfH = remember(quietCount) { FloatArray(quietCount) }

        Canvas(Modifier.fillMaxSize()) {
            // Read here, in the draw phase: the frame redraws without the
            // screen recomposing, and the word timing is never behind.
            val t = drift()
            val now = position()
            // The sung word stands at its own star, in the same scatter the rest
            // of the line uses, clamped so it is always fully on screen. That is
            // what makes the highlight travel across the map as the line moves
            // instead of sitting in one place.
            val focus = if (current != null && activeLayout != null) {
                val home = sky.homeFor(current, activeInLine)
                val halfW = activeLayout.size.width / 2f
                val halfH = activeLayout.size.height / 2f
                Offset(
                    (w * (0.5f + home.first)).coerceIn(halfW + edge, w - halfW - edge),
                    (h * (0.5f + home.second)).coerceIn(halfH + edge, h - halfH - edge),
                )
            } else {
                Offset(w * 0.5f, h * 0.44f)
            }
            sky.draw(this, t, tier)

            // The sung word's landing: it arrives at 1.06 and settles to 1.
            val progress = current?.let { word ->
                val span = (word.endMs - word.startMs).coerceAtLeast(1L)
                ((now - word.startMs).toFloat() / span).coerceIn(0f, 1f)
            } ?: 0f

            // No wash of any kind behind the word: every gradient tried there
            // left a visible edge on the photograph.

            // The rest of the line: small, muted, scattered around the word
            // being sung, and drifting with the sky.
            if (line != null && activeInLine >= 0) {
                var placed = 0
                for (index in line.indices) {
                    if (index == activeInLine) continue
                    val layout = quietLayouts.getOrNull(index) ?: continue
                    if (index * 2 + 1 >= anchors.size) continue
                    val halfW = layout.size.width / 2f
                    val halfH = layout.size.height / 2f
                    // Keep a scattered word on the screen: the outer ones sit
                    // far enough out to run off the edge otherwise. Then a
                    // stagger by position in the line, so words that land close
                    // in x start apart rather than on top of each other.
                    val stagger = ((index % 3) - 1) * 0.115f
                    quietX[placed] = (focus.x + anchors[index * 2] * w)
                        .coerceIn(halfW + edge, w - halfW - edge)
                    quietY[placed] = (focus.y + (anchors[index * 2 + 1] + stagger) * h)
                        .coerceIn(halfH + edge, h - halfH - edge)
                    quietHalfW[placed] = halfW
                    quietHalfH[placed] = halfH
                    placed++
                }
                // The clamp can still push two words onto each other at an
                // edge, so separate them: three passes is plenty for a line of
                // six, and it holds wherever the clamp put them. Float maths on
                // reused arrays, so it costs nothing per frame.
                repeat(3) {
                    for (a in 0 until placed) {
                        for (b in a + 1 until placed) {
                            val needX = quietHalfW[a] + quietHalfW[b] + 16f
                            val needY = quietHalfH[a] + quietHalfH[b] + 8f
                            val dx = quietX[b] - quietX[a]
                            val dy = quietY[b] - quietY[a]
                            if (abs(dx) < needX && abs(dy) < needY) {
                                val dir = if (dy >= 0f) 1f else -1f
                                quietY[b] = (quietY[b] + dir * (needY - abs(dy)))
                                    .coerceIn(quietHalfH[b] + edge, h - quietHalfH[b] - edge)
                            }
                        }
                    }
                }
                var at = 0
                for (index in line.indices) {
                    if (index == activeInLine) continue
                    val layout = quietLayouts.getOrNull(index) ?: continue
                    if (index * 2 + 1 >= anchors.size) continue
                    // Muted, not muddy: a clean grey-gold that holds up as a
                    // word, thinning only as it gets further from the one being
                    // sung. Words already sung stay a little stronger than the
                    // ones still to come.
                    val steps = abs(index - activeInLine)
                    val ink = if (index <= activeInLine) {
                        (0.70f - 0.08f * steps).coerceAtLeast(0.34f)
                    } else {
                        0.34f
                    }
                    drawText(
                        textLayoutResult = layout,
                        color = ConstellationQuiet.copy(alpha = ink),
                        topLeft = Offset(
                            quietX[at] - layout.size.width / 2f,
                            quietY[at] - layout.size.height / 2f,
                        ),
                    )
                    at++
                }
            }

            if (activeLayout != null) {
                val settle = 1f + 0.06f * (1f - progress) * (1f - progress)
                val cw = activeLayout.size.width * settle
                val ch = activeLayout.size.height * settle
                drawCircle(brush = bloom, radius = max(cw, ch) * 1.5f, center = focus)
                drawCircle(brush = glow, radius = max(cw, ch) * 0.8f, center = focus)
                val topLeft = Offset(focus.x - cw / 2f, focus.y - ch / 2f)
                scale(settle, settle, focus) {
                    // A shadow under the glyphs: a dark copy of the word itself,
                    // a touch lower. It follows the letter shapes, so there is no
                    // boundary anywhere for a photograph to show.
                    drawText(
                        textLayoutResult = activeLayout,
                        color = Color.Black.copy(alpha = 0.38f),
                        topLeft = topLeft + Offset(0f, ch * 0.05f),
                    )
                    drawText(textLayoutResult = activeLayout, topLeft = topLeft)
                }
            }
        }
    }
}

/** The fixed log tag a session's diagnostics are written under. */
private const val ConstellationTag = "BeatifyConstellation"

internal object ConstellationStats {
    /** Smoothed frame time in milliseconds, or 0 when the screen is not up. */
    var frameMs: Float = 0f

    /** The tier the sky is being drawn at: 0 full, 1 fewer particles, 2 thinner sky. */
    var tier: Int = 0

    /** Frames counted since the screen opened. */
    var frames: Int = 0

    /** The slowest frame since the screen opened, in milliseconds. */
    var worstMs: Float = 0f

    private var totalMs: Float = 0f

    val averageMs: Float get() = if (frames == 0) 0f else totalMs / frames

    fun record(ms: Float) {
        frames++
        totalMs += ms
        if (ms > worstMs) worstMs = ms
    }

    fun reset() {
        frameMs = 0f
        tier = 0
        frames = 0
        worstMs = 0f
        totalMs = 0f
    }
}

/** The gold the sung word is drawn in, and the muted ink the others get. */
private val ConstellationGold = Color(0xFFF2C56B)
private val ConstellationQuiet = Color(0xFFE6DECC)

/** One word of a lyric line, with the stretch of the song it is sung over. */
internal class ConstellationWord(val startMs: Long, val endMs: Long, val text: String, val line: Int)

/**
 * The word being sung at [positionMs], or -1 before the first one. A binary
 * search over stamps that are already in order.
 */
private fun activeWordAt(words: List<ConstellationWord>, positionMs: Long): Int {
    var lo = 0
    var hi = words.size - 1
    var found = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (words[mid].startMs <= positionMs) {
            found = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return found
}

/**
 * Every word of [lines] in time order, tagged with the line it belongs to.
 * Real word stamps where the source has them; a line with nothing finer than
 * its own stamp is one word held until the next line, never a sweep invented
 * out of letter counts.
 */
internal fun constellationWords(lines: List<LyricLine>): List<ConstellationWord> {
    val out = ArrayList<ConstellationWord>()
    lines.forEachIndexed { index, line ->
        if (line.isGap) return@forEachIndexed
        val next = lines.drop(index + 1).firstOrNull { !it.isGap && it.timeMs > line.timeMs }?.timeMs
        val end = (line.sungUntilMs ?: next ?: (line.timeMs + 4000L)).coerceAtLeast(line.timeMs + 300L)
        if (line.isWordSynced) {
            line.words.forEach { word ->
                val text = word.text.trim().replace("(", "").replace(")", "")
                if (text.isNotEmpty()) {
                    out.add(ConstellationWord(word.startMs, word.endMs.coerceAtLeast(word.startMs + 1), text, index))
                }
            }
        } else {
            val text = line.text.replace("(", "").replace(")", "").trim()
            if (text.isNotEmpty()) out.add(ConstellationWord(line.timeMs, end, text, index))
        }
    }
    out.sortBy { it.startMs }
    return out
}

/**
 * The sky: a seeded field of stars, thin links between the ones that came out
 * close, and a few slow particles, all in flat arrays built once per track.
 * Nothing here allocates while drawing — a frame is arithmetic on these arrays
 * and a handful of circles and lines.
 */
private class ConstellationSky(seed: Int) {

    private val count = 64
    private val x = FloatArray(count)
    private val y = FloatArray(count)
    private val radius = FloatArray(count)
    private val brightness = FloatArray(count)
    private val phase = FloatArray(count)
    private val speed = FloatArray(count)
    private val sway = FloatArray(count)

    private val particleCount = 18
    private val particleX = FloatArray(particleCount)
    private val particleY = FloatArray(particleCount)
    private val particleRise = FloatArray(particleCount)
    private val particlePhase = FloatArray(particleCount)

    /** Pairs of star indices joined by a line, chosen once from their distance. */
    private val links = IntArray(2 * 72)
    private val linkCount: Int

    init {
        val random = Random(seed)
        // A coarse grid with one jittered star per cell, so the sky spreads
        // over the screen instead of clumping the way pure random does.
        val cols = 11
        val rows = 6
        for (i in 0 until count) {
            val gx = i % cols
            val gy = (i / cols) % rows
            x[i] = (gx + 0.15f + random.nextFloat() * 0.7f) / cols
            y[i] = (gy + 0.15f + random.nextFloat() * 0.7f) / rows
            radius[i] = 0.6f + random.nextFloat() * random.nextFloat() * 3.4f
            brightness[i] = 0.30f + random.nextFloat() * 0.60f
            phase[i] = random.nextFloat() * 6.2832f
            speed[i] = 0.05f + random.nextFloat() * 0.12f
            sway[i] = 0.006f + random.nextFloat() * 0.016f
        }
        for (i in 0 until particleCount) {
            particleX[i] = random.nextFloat()
            particleY[i] = random.nextFloat()
            particleRise[i] = 0.004f + random.nextFloat() * 0.010f
            particlePhase[i] = random.nextFloat() * 6.2832f
        }
        var at = 0
        for (a in 0 until count) {
            var linked = 0
            for (b in a + 1 until count) {
                if (linked >= 2) break
                val dx = x[a] - x[b]
                val dy = y[a] - y[b]
                if (dx * dx + dy * dy < 0.011f) {
                    if (at + 1 < links.size) {
                        links[at++] = a
                        links[at++] = b
                    }
                    linked++
                }
            }
        }
        linkCount = at
    }

    fun draw(scope: DrawScope, time: Float, tier: Int) {
        with(scope) {
            val w = size.width
            val h = size.height
            val stars = if (tier >= 2) (count * 2) / 3 else count

            if (tier == 0) {
                for (i in 0 until particleCount) {
                    val py = ((particleY[i] - time * particleRise[i]) % 1f + 1f) % 1f
                    val px = particleX[i] + sin(time * 0.3f + particlePhase[i]) * 0.01f
                    drawCircle(
                        color = Color.White.copy(alpha = 0.10f),
                        radius = 1.1f,
                        center = Offset(px * w, py * h),
                    )
                }
            }

            var i = 0
            while (i < linkCount) {
                val a = links[i]
                val b = links[i + 1]
                i += 2
                if (a >= stars || b >= stars) continue
                val pulse = 0.5f + 0.5f * sin(time * 0.6f + phase[a])
                drawLine(
                    color = Color.White.copy(alpha = 0.10f + 0.09f * pulse),
                    start = Offset(
                        (x[a] + sin(time * speed[a] + phase[a]) * sway[a]) * w,
                        (y[a] + cos(time * speed[a] * 0.8f + phase[a]) * sway[a]) * h,
                    ),
                    end = Offset(
                        (x[b] + sin(time * speed[b] + phase[b]) * sway[b]) * w,
                        (y[b] + cos(time * speed[b] * 0.8f + phase[b]) * sway[b]) * h,
                    ),
                    strokeWidth = 1.2f,
                )
            }

            for (s in 0 until stars) {
                val px = (x[s] + sin(time * speed[s] + phase[s]) * sway[s]) * w
                val py = (y[s] + cos(time * speed[s] * 0.8f + phase[s]) * sway[s]) * h
                val twinkle = 0.7f + 0.3f * sin(time * 0.9f + phase[s] * 3f)
                val alpha = (brightness[s] * twinkle).coerceIn(0f, 1f)
                drawCircle(
                    color = Color.White.copy(alpha = alpha),
                    radius = radius[s] * 1.5f,
                    center = Offset(px, py),
                )
                if (tier == 0 && radius[s] > 1.8f) {
                    drawCircle(
                        color = ConstellationGold.copy(alpha = alpha * 0.14f),
                        radius = radius[s] * 4.5f,
                        center = Offset(px, py),
                    )
                }
            }
        }
    }

    /**
     * The star a word stands on when it is the one being sung, as a fraction of
     * the screen from its middle. Seeded by the word itself, so every word has
     * its own point on the map and the highlight moves as the line advances.
     */
    fun homeFor(word: ConstellationWord, index: Int): Pair<Float, Float> {
        val random = Random(word.startMs.toInt() xor (index * 0x85EBCA6B.toInt()))
        return Pair(
            (random.nextFloat() - 0.5f) * 0.56f,
            (random.nextFloat() - 0.5f) * 0.46f,
        )
    }

    /**
     * Where a word that is not being sung sits, as a fraction of the screen
     * from the sung word's own place. Out to either side, further for the words
     * further from it, with the height scattered so a line rings the word being
     * sung instead of sitting in a row beside it. Seeded by the word, so a line
     * always lands the same way.
     */
    fun anchorFor(word: ConstellationWord, index: Int, activeIndex: Int): Pair<Float, Float> {
        val random = Random(word.startMs.toInt() xor (index * 0x9E3779B1.toInt()))
        val side = if (index < activeIndex) -1f else 1f
        val steps = abs(index - activeIndex)
        return Pair(
            (side * (0.11f + 0.055f * steps) * (0.85f + 0.4f * random.nextFloat())).coerceIn(-0.44f, 0.44f),
            ((random.nextFloat() - 0.5f) * (0.30f + 0.06f * steps)).coerceIn(-0.34f, 0.34f),
        )
    }
}

/** A four-point sparkle: the little star the reference video puts beside the word. */
private fun DrawScope.sparkleRemoved() = Unit

