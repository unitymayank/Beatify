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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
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

    // The drift of the whole map is the playback clock, not the wall clock: a
    // seek lands the sky and the words in the same place, and a pause holds them
    // still. The frame callback below only measures frames.
    val frameMs = remember(trackKey) { mutableFloatStateOf(16f) }
    LaunchedEffect(trackKey, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val ms = (now - last) / 1_000_000f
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
            drift = { clock.longValue / 1000f },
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

        // The reference animation's numbers are its own 864x506 stage pixels;
        // everything below is those numbers times [unit]. [unit] is bound by both
        // axes, so on a wide frame the height sets the scale and on a portrait
        // frame the width does, and the constellation stays the same relative
        // size either way instead of overflowing a narrow screen.
        val unit = min(h / 506f, w / 864f)
        val stage = 506f * unit
        val basePx = 42f * unit
        val boldStyle = remember(face, basePx, pxToSp) {
            TextStyle(
                fontFamily = face,
                fontWeight = FontWeight.Bold,
                fontSize = (basePx * pxToSp).sp,
                color = ConstellationInkGold,
            )
        }
        val lightStyle = remember(face, basePx, pxToSp) {
            TextStyle(
                fontFamily = face,
                fontWeight = FontWeight.Medium,
                fontSize = (basePx * pxToSp).sp,
                color = ConstellationInkGold,
            )
        }
        // Measured once per line: the size ramp is a scale about the word's own
        // centre, not a fresh measurement on every frame.
        val boldLayouts: List<TextLayoutResult> = remember(line, boldStyle) {
            line.orEmpty().map { measurer.measure(it.text, boldStyle, maxLines = 1) }
        }
        val lightLayouts: List<TextLayoutResult> = remember(line, lightStyle) {
            line.orEmpty().map { measurer.measure(it.text, lightStyle, maxLines = 1) }
        }
        val count = line?.size ?: 0
        val lineKey = line?.firstOrNull()?.startMs ?: 0L
        // Each word's star: a fixed point of its own, laid out once per line and
        // never moved as a group. The line meanders over the frame in the order
        // it is sung, so the light jumps from point to point.
        // Which side of its star a label hangs on, alternating down the line, and
        // a small nudge along it, so neighbouring labels do not land on each
        // other. Both are fixed per line, like the points.
        val sides = remember(count, seed) {
            FloatArray(count) { index -> if (((index + (seed and 1)) and 1) == 0) 1f else -1f }
        }
        // The box each label occupies, in stage units, at both sizes it is ever
        // drawn at: full size while the word is the one being sung, and the
        // receded size after. Points are placed so no two boxes that can be on
        // screen together ever overlap.
        val labelBoxes = remember(boldLayouts, lightLayouts, stage) {
            FloatArray(line.orEmpty().size * 4).also { out ->
                line.orEmpty().forEachIndexed { index, _ ->
                    val full = boldLayouts[index]
                    val small = lightLayouts[index]
                    out[index * 4] = full.size.width / stage
                    out[index * 4 + 1] = small.size.width * (19f / 42f) / stage
                    out[index * 4 + 2] = full.size.height / stage
                    out[index * 4 + 3] = small.size.height * (19f / 42f) / stage
                }
            }
        }
        // How far a star may sit from the middle before its label would run off
        // the frame. The band grows to the frame rather than the walk being
        // clamped to the reference's small one, so a long line spreads out
        // instead of piling up.
        val xLimit = (w * 0.5f) / stage - 0.14f
        val yLimit = (h * 0.5f) / stage - 0.16f
        // A line crosses most of the frame from its first word to its last.
        val travel = min(0.80f * (w / stage), 2f * xLimit.coerceAtLeast(0.2f))
        val stars = remember(line, seed, labelBoxes, sides, xLimit, yLimit, travel) {
            starPointsFor(
                line,
                seed xor lineKey.toInt() xor (lineKey ushr 32).toInt(),
                labelBoxes,
                sides,
                xLimit.coerceAtLeast(0.2f),
                yLimit.coerceAtLeast(0.2f),
                travel,
            )
        }
        val nudges = remember(count, seed, unit) {
            val random = Random(seed xor 0x5F356495)
            FloatArray(count) { (random.nextFloat() * 2f - 1f) * 22f * unit }
        }

        Canvas(Modifier.fillMaxSize()) {
            // Read here, in the draw phase: the frame redraws without the
            // screen recomposing, and the word timing is never behind.
            val t = drift()
            val now = position()
            if (ConstellationProbe.enabled) ConstellationProbe.begin()
            sky.draw(this, t, tier)
            if (line.isNullOrEmpty()) return@Canvas

            // The line's own fade, so a line arrives and leaves without a cut.
            val lineIn = line.first().startMs
            val lineOut = line.last().endMs
            val fadeIn = ((now - lineIn).toFloat() / ConstellationFadeMs).coerceIn(0f, 1f)
            val fadeOut = ((lineOut - now).toFloat() / ConstellationFadeMs).coerceIn(0f, 1f)
            val out = min(fadeIn, fadeOut)
            if (out <= 0f) return@Canvas

            for (index in line.indices) {
                val word = line[index]
                if (now < word.startMs) continue
                // The word it gives way to: the next word of the line, or the end
                // of the line for the last one.
                val nextStart = if (index + 1 < line.size) line[index + 1].startMs else lineOut
                val age = (now - word.startMs).toFloat()
                val grow = easeOutCubic(age / 250f)
                val m = easeOutCubic((now - nextStart).toFloat() / 350f)
                val starX = w * 0.5f + stars[index * 2] * stage
                val starY = h * 0.5f + stars[index * 2 + 1] * stage
                val tone = wordTone(m)

                // The link: the constellation line drawing out from the previous
                // star to this one, over a fifth of a second.
                if (index > 0) {
                    val k = easeOutCubic(age / 220f)
                    drawLine(
                        color = tone.copy(alpha = out * mixF(0.85f, 0.2f, m)),
                        start = Offset(
                            w * 0.5f + stars[(index - 1) * 2] * stage,
                            h * 0.5f + stars[(index - 1) * 2 + 1] * stage,
                        ),
                        end = Offset(
                            mixF(w * 0.5f + stars[(index - 1) * 2] * stage, starX, k),
                            mixF(h * 0.5f + stars[(index - 1) * 2 + 1] * stage, starY, k),
                        ),
                        strokeWidth = mixF(2.2f, 1f, m) * unit,
                    )
                }
                // The ring of the arrival, while the word is still the current
                // one: it expands and goes.
                if (m < 1f) {
                    drawCircle(
                        color = wordTone(0f).copy(alpha = out * (1f - m) * 0.3f),
                        radius = (8f + 18f * grow) * unit,
                        center = Offset(starX, starY),
                        style = Stroke(width = 1.5f * unit),
                    )
                }
                // The star itself: a four point spark with a soft halo, shrinking
                // as the word recedes.
                drawSpark(
                    centre = Offset(starX, starY),
                    radius = mixF(15f * grow, 7f, m) * unit,
                    glow = mixF(16f, 4f, m) * unit,
                    colour = tone.copy(alpha = out * mixF(1f, 0.6f, m)),
                )
                // The word: gold and bold while it is the one being sung, then
                // smaller, paler, lighter and further from its star, until it
                // fades out in place.
                val fadeAfterNext = 1f - ((now - nextStart - 1300f) / 700f).coerceIn(0f, 1f)
                val ink = out * grow * mixF(1f, 0.85f, m) * fadeAfterNext
                if (ink > 0.01f) {
                    val layout = if (m < 0.5f) boldLayouts[index] else lightLayouts[index]
                    val sizePx = mixF(42f, 19f, m) * mixF(0.75f, 1f, grow) * unit
                    val scaleF = sizePx / basePx
                    val centre = Offset(
                        starX + nudges[index],
                        starY + sides[index] * mixF(57f, 35f, m) * unit,
                    )
                    val topLeft = Offset(
                        centre.x - layout.size.width / 2f,
                        centre.y - layout.size.height / 2f,
                    )
                    if (ConstellationProbe.enabled && ink > 0.05f) {
                        ConstellationProbe.add(
                            centre.x,
                            centre.y,
                            layout.size.width * scaleF / 2f,
                            layout.size.height * scaleF / 2f,
                        )
                    }
                    scale(scaleF, scaleF, centre) {
                        drawText(
                            textLayoutResult = layout,
                            color = Color.Black.copy(alpha = 0.45f * ink),
                            topLeft = topLeft + Offset(1.5f * unit, 1.5f * unit),
                        )
                        drawText(
                            textLayoutResult = layout,
                            color = tone.copy(alpha = ink),
                            topLeft = topLeft,
                        )
                    }
                }
            }
        }
    }
}

/** A four point spark with a soft halo, drawn as the file's spark() does. */
private fun DrawScope.drawSpark(centre: Offset, radius: Float, glow: Float, colour: Color) {
    if (radius <= 0.1f) return
    val halo = max(radius * 2.4f, glow * 1.8f)
    drawCircle(
        brush = Brush.radialGradient(
            0f to colour.copy(alpha = colour.alpha * 0.55f),
            0.45f to colour.copy(alpha = colour.alpha * 0.16f),
            1f to Color.Transparent,
            center = centre,
            radius = halo,
        ),
        radius = halo,
        center = centre,
    )
    val k = radius * 0.14f
    val star = Path().apply {
        moveTo(centre.x, centre.y - radius)
        lineTo(centre.x + k, centre.y - k)
        lineTo(centre.x + radius, centre.y)
        lineTo(centre.x + k, centre.y + k)
        lineTo(centre.x, centre.y + radius)
        lineTo(centre.x - k, centre.y + k)
        lineTo(centre.x - radius, centre.y)
        lineTo(centre.x - k, centre.y - k)
        close()
    }
    drawPath(star, colour)
}

/** The file's ease: out cubic, clamped to the unit interval. */
private fun easeOutCubic(v: Float): Float {
    val c = v.coerceIn(0f, 1f)
    val inv = 1f - c
    return 1f - inv * inv * inv
}

private fun mixF(from: Float, to: Float, m: Float): Float = from + (to - from) * m

/** The tone ramp: warm gold at the head of the line, pale at the tail. */
private fun wordTone(m: Float): Color = Color(
    red = mixF(222f, 226f, m) / 255f,
    green = mixF(169f, 226f, m) / 255f,
    blue = mixF(6f, 212f, m) / 255f,
)

/** The fixed log tag a session's diagnostics are written under. */
private const val ConstellationTag = "BeatifyConstellation"

/** How long the light takes to travel along the chain to the next word. */
private const val ConstellationTravelMs = 220f

/** How long the sung word takes to glide from the previous word's star. */
private const val ConstellationGlideMs = 900f

/** How long a line takes to fade up, and to fade away. */
private const val ConstellationFadeMs = 320f

/** The slow drift of the whole map: long periods, small amplitude. */
private const val ConstellationDriftSpeedX = 0.055f
private const val ConstellationDriftSpeedY = 0.041f
private const val ConstellationDriftAmpX = 0.022f
private const val ConstellationDriftAmpY = 0.016f

/**
 * Test hook: when enabled, the stage records the box of every label it actually
 * drew, so a render test can count overlaps instead of trusting a still. Off in
 * the app, so a frame costs nothing.
 */
internal object ConstellationProbe {
    var enabled = false
    var boxes: FloatArray = FloatArray(0)
    var count: Int = 0

    fun begin() {
        count = 0
    }

    fun add(centreX: Float, centreY: Float, halfWidth: Float, halfHeight: Float) {
        if (count * 4 + 4 > boxes.size) {
            val next = FloatArray(maxOf(64, boxes.size * 2))
            boxes.copyInto(next, 0, 0, count * 4)
            boxes = next
        }
        boxes[count * 4] = centreX
        boxes[count * 4 + 1] = centreY
        boxes[count * 4 + 2] = halfWidth
        boxes[count * 4 + 3] = halfHeight
        count++
    }
}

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

/** The gold a word starts as and the pale it recedes to, as the file draws them. */
private val ConstellationInkGold = Color(0xFFDEA906)

/** The gold the sung word is drawn in, and the muted ink the others get. */
private val ConstellationGold = Color(0xFFF2C56B)
private val ConstellationQuiet = Color(0xFFE6DECC)

/** One word of a lyric line, with the stretch of the song it is sung over. */
internal class ConstellationWord(val startMs: Long, val endMs: Long, val text: String, val line: Int)

/**
 * The word being sung at [positionMs], or -1 before the first one. A binary
 * search over stamps that are already in order.
 */
internal fun activeWordAt(words: List<ConstellationWord>, positionMs: Long): Int {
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


/**
 * Where each word's star sits, in stage units: one stage unit is the reference's
 * 506 px stage height.
 *
 * The line travels: the first word starts on one side of the frame, each step
 * carries the walk across by the same horizontal amount, and the last word ends
 * on the other side, so a full line crosses most of the width. The randomness
 * lives in the vertical wander and in the angle, so the chain meanders across
 * the frame instead of walking off the top or bottom. The direction of travel is
 * fixed within a line.
 *
 * A step is only taken where the two labels that could meet cannot intersect:
 * clearing either axis is enough, and the boxes compared are the sizes those
 * labels are actually drawn at, the word just before this one still full size
 * and anything older already receded. Same seed per track and line.
 */
private fun starPointsFor(
    line: List<ConstellationWord>?,
    seed: Int,
    labelBoxes: FloatArray,
    sides: FloatArray,
    xLimit: Float,
    yLimit: Float,
    travel: Float,
): FloatArray {
    val n = line?.size ?: 0
    val out = FloatArray(n * 2)
    if (n == 0) return out
    val random = Random(seed)
    // A word is gone 2 s after the next one starts, which at ordinary lyric pace
    // is at most five words back.
    val window = 5
    val drift = if ((seed and 2) == 0) travel else -travel
    val stepX = drift / (n - 1).coerceAtLeast(1)
    var x = (-drift * 0.5f).coerceIn(-xLimit, xLimit)
    // The band the walk may wander in, up and down. It is shallow on purpose:
    // the reference crosses the frame from one side to the other and only dips
    // and rises a little on the way, which is what makes it read as travelling
    // left to right. Searching the whole height instead let a step climb as far
    // as it travelled, so a line could head off in any direction and the chain
    // stopped reading as a crossing at all.
    val yBand = minOf(yLimit, 0.22f)
    var y = (random.nextFloat() * 2f - 1f) * yBand * 0.45f
    out[0] = x
    out[1] = y
    for (i in 1 until n) {
        val first = maxOf(0, i - window)
        // The plain step only: the horizontal budget is the line's, so spending
        // more than a step here would leave the tail of the line with nowhere to
        // go and pile the last words on the frame edge. Clearance is won
        // vertically instead, where the band is free.
        val plainX = (x + stepX).coerceIn(-xLimit, xLimit)
        var placed = false
        var bestY = y
        var bestRoom = -1e9f
        // Every height in the band, nearest to where the walk already is first:
        // a small wander keeps the alternating label sides doing their work, and
        // the chain only reaches further up or down the frame when it has to.
        for (k in 0 until 161) {
            val reach = (k + 1) / 160f
            val jitter = if ((k and 1) == 0) reach else -reach
            val ny = (y + jitter * yBand).coerceIn(-yBand, yBand)
            var room = 1e9f
            for (j in first until i) {
                room = min(room, roomBetween(plainX, ny, out, i, j, labelBoxes, sides))
            }
            if (room > 0f) {
                out[i * 2] = plainX
                out[i * 2 + 1] = ny
                x = plainX
                y = ny
                placed = true
                break
            }
            if (room > bestRoom) {
                bestRoom = room
                bestY = ny
            }
        }
        if (!placed) {
            // Nothing in the band cleared: take the roomiest and let the counted
            // overlap check report it rather than passing quietly.
            out[i * 2] = plainX
            out[i * 2 + 1] = bestY
            x = plainX
            y = bestY
        }
    }
    return out
}

/**
 * How much room a candidate star leaves between its label and the label of the
 * word at [j]: positive when either axis already separates the two boxes, which
 * is enough for them not to intersect. The labels hang off their stars, so the
 * offsets are part of the test, at both ends of the range a receding word passes
 * through.
 */
private fun roomBetween(
    nx: Float,
    ny: Float,
    placed: FloatArray,
    i: Int,
    j: Int,
    boxes: FloatArray,
    sides: FloatArray,
): Float {
    val stillFull = j == i - 1
    val widthI = boxes.getOrElse(i * 4) { 0.1f }
    val heightI = boxes.getOrElse(i * 4 + 2) { 0.07f }
    val widthJ = boxes.getOrElse(j * 4 + (if (stillFull) 0 else 1)) { 0.1f }
    val heightJ = boxes.getOrElse(j * 4 + (if (stillFull) 2 else 3)) { 0.07f }
    val needX = (widthI + widthJ) / 2f + 0.05f
    val needY = (heightI + heightJ) / 2f + 0.04f
    val dx = abs(nx - placed[j * 2])
    val sideI = sides.getOrElse(i) { 1f }
    val sideJ = sides.getOrElse(j) { 1f }
    val labelI = ny
    var worst = -1e9f
    // Both ends of the glide for both words, not just this one: a pair that
    // clears while one is full size can still meet when both have receded to the
    // shorter offset, so all four combinations are tested.
    for (offsetI in floatArrayOf(35f / 506f, 57f / 506f)) {
        for (offsetJ in floatArrayOf(35f / 506f, 57f / 506f)) {
            val labelJ = placed[j * 2 + 1] + sideJ * offsetJ
            val room = max(needX - dx, needY - abs(labelI + sideI * offsetI - labelJ))
            if (room > worst) worst = room
        }
    }
    return worst
}
