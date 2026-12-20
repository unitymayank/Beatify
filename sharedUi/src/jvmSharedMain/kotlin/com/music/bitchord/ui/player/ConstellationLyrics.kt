package com.music.bitchord.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.lyrics.LyricLine
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Constellation lyrics: the sideways full screen as a night sky over the
 * sleeve. Every word of the line is a star in it, the one being sung the
 * largest and warm gold, the rest small and muted around it, and a quiet
 * constellation of its own drifting behind.
 *
 * The sky is seeded from the track, so the same song always draws the same
 * stars, and it moves by a frame clock rather than by regenerating anything:
 * nothing here is random from one frame to the next. The words themselves run
 * on the lyrics clock, so seeks, pauses, speed and the lyrics offset all land
 * exactly where the panel would put them.
 */
@Composable
internal fun ConstellationLyrics(
    lines: List<LyricLine>,
    trackKey: Any,
    playhead: LyricPlayhead,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val words = remember(lines) { starWords(lines) }
    val clock = rememberLyricClock(trackKey, playhead, isPlaying)
    val sky = remember(trackKey) { ConstellationSky(seed = trackKey.hashCode()) }

    // The word being sung: the last one whose stamp has passed, and the one
    // before it, which is still fading. Derived, so a frame inside one word
    // reads the clock without recomposing anything.
    val active by remember(words) {
        derivedStateOf {
            val t = clock.longValue
            var lo = 0
            var hi = words.size - 1
            var found = -1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (words[mid].startMs <= t) {
                    found = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            found
        }
    }

    // One clock for the drift, advanced only while this is on screen and the
    // music is playing. Read inside the draw lambda, so a frame costs a draw
    // and not a recomposition.
    val drift = remember(trackKey) { mutableFloatStateOf(0f) }
    LaunchedEffect(trackKey, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) drift.floatValue += (now - last) / 1_000_000_000f
                last = now
            }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val face = LyricsFontStyle.family ?: FontFamily.Default
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val pxToSp = 1f / (density.density * density.fontScale)

        val current = words.getOrNull(active)
        val line = remember(active, words) {
            current?.let { word -> words.filter { it.line == word.line } }
        }
        val activeInLine = line?.indexOfFirst { it === current } ?: -1

        // Sizes follow the screen, so the same composition holds on a tablet
        // and on a phone held sideways.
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
        val activeLayout = remember(current?.text, activeStyle) {
            current?.let { measurer.measure(it.text, activeStyle, maxLines = 1) }
        }
        val quietLayouts = remember(line, quietStyle) {
            line.orEmpty().map { measurer.measure(it.text, quietStyle, maxLines = 1) }
        }
        val anchors = remember(line, activeInLine, sky) {
            line.orEmpty().mapIndexed { index, word -> sky.anchorFor(word, index, activeInLine) }
        }
        // A soft dark pool under the sung word, so it reads over a bright
        // sleeve without the artwork having to be dulled all over.
        val shade = remember {
            Brush.radialGradient(
                0f to Color.Black.copy(alpha = 0.32f),
                0.6f to Color.Black.copy(alpha = 0.12f),
                1f to Color.Transparent,
            )
        }
        val glow = remember(activePx) {
            Brush.radialGradient(
                0f to ConstellationGold.copy(alpha = 0.20f),
                0.45f to ConstellationGold.copy(alpha = 0.07f),
                1f to Color.Transparent,
            )
        }

        // Where the sung word sits: right of centre, a little above the middle,
        // clear of the sleeve's own subject on the left.
        val focusX = w * 0.62f
        val focusY = h * 0.44f

        Canvas(Modifier.fillMaxSize()) {
            val t = drift.floatValue
            sky.draw(this, t, focus = Offset(focusX, focusY), shade = shade, activePulse = activeLayout != null)

            // The rest of the line: small, muted, scattered around the word
            // being sung, and gently drifting with the sky.
            if (line != null && activeInLine >= 0) {
                line.forEachIndexed { index, word ->
                    if (index == activeInLine) return@forEachIndexed
                    val layout = quietLayouts.getOrNull(index) ?: return@forEachIndexed
                    val anchor = anchors.getOrNull(index) ?: return@forEachIndexed
                    val x = focusX + anchor.first * w
                    val y = focusY + anchor.second * h
                    val sung = clock.longValue >= word.startMs
                    val alpha = if (sung) 0.55f else 0.30f
                    drawText(
                        textLayoutResult = layout,
                        color = ConstellationQuiet.copy(alpha = alpha),
                        topLeft = Offset(x - layout.size.width / 2f, y - layout.size.height / 2f),
                    )
                }
            }

            // The word being sung, with its glow and its sparkle.
            if (activeLayout != null) {
                val progress = current?.let { word ->
                    val span = (word.endMs - word.startMs).coerceAtLeast(1L)
                    ((clock.longValue - word.startMs).toFloat() / span).coerceIn(0f, 1f)
                } ?: 0f
                // Lands big and settles: it arrives at 1.06 and eases to 1.
                val settle = 1f + 0.06f * (1f - progress).let { it * it }
                val cw = activeLayout.size.width * settle
                val ch = activeLayout.size.height * settle
                val centre = Offset(focusX, focusY)
                drawCircle(
                    brush = glow,
                    radius = max(cw, ch) * 0.95f,
                    center = centre,
                )
                val topLeft = Offset(centre.x - cw / 2f, centre.y - ch / 2f)
                scale(settle, pivot = centre) {
                    drawText(textLayoutResult = activeLayout, topLeft = topLeft)
                }
                sparkle(Offset(centre.x + cw / 2f + ch * 0.28f, centre.y - ch * 0.42f), ch * 0.16f, t)
            }
        }
    }
}

/** The gold the sung word is drawn in, and the muted ink the others get. */
private val ConstellationGold = Color(0xFFF2C56B)
private val ConstellationQuiet = Color(0xFFDCE7E1)

/** One word of a lyric line, with the stretch of the song it is sung over. */
private class StarWord(val startMs: Long, val endMs: Long, val text: String, val line: Int)

/**
 * Every word of [lines] in time order, tagged with the line it belongs to.
 * Real word stamps where the source has them; a line with nothing finer than
 * its own stamp is one word held until the next line, never a sweep invented
 * out of letter counts.
 */
private fun starWords(lines: List<LyricLine>): List<StarWord> {
    val out = ArrayList<StarWord>()
    lines.forEachIndexed { index, line ->
        if (line.isGap) return@forEachIndexed
        val next = lines.drop(index + 1).firstOrNull { !it.isGap && it.timeMs > line.timeMs }?.timeMs
        val end = (line.sungUntilMs ?: next ?: (line.timeMs + 4000L)).coerceAtLeast(line.timeMs + 300L)
        if (line.isWordSynced) {
            line.words.forEach { word ->
                val text = word.text.trim().replace("(", "").replace(")", "")
                if (text.isNotEmpty()) {
                    out.add(StarWord(word.startMs, word.endMs.coerceAtLeast(word.startMs + 1), text, index))
                }
            }
        } else {
            val text = line.text.replace("(", "").replace(")", "").trim()
            if (text.isNotEmpty()) out.add(StarWord(line.timeMs, end, text, index))
        }
    }
    out.sortBy { it.startMs }
    return out
}

/**
 * The sky behind the words: a seeded, stable field of stars with thin links
 * between the ones that came out close, each with its own size, brightness and
 * slow orbit. Built once per track and never regenerated — what moves is time,
 * not the arrangement.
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

    /** Pairs of star indices joined by a line, chosen once from their distance. */
    private val links = IntArray(2 * 72)

    init {
        val random = Random(seed)
        // A coarse grid with one jittered star per cell, so the sky spreads
        // over the screen instead of clumping the way pure random does.
        val cols = 11
        val rows = 6
        for (i in 0 until count) {
            val cell = i
            val gx = cell % cols
            val gy = (cell / cols) % rows
            x[i] = (gx + 0.15f + random.nextFloat() * 0.7f) / cols
            y[i] = (gy + 0.15f + random.nextFloat() * 0.7f) / rows
            radius[i] = 0.7f + random.nextFloat() * 1.7f
            brightness[i] = 0.22f + random.nextFloat() * 0.55f
            phase[i] = random.nextFloat() * 6.2832f
            speed[i] = 0.05f + random.nextFloat() * 0.12f
            sway[i] = 0.006f + random.nextFloat() * 0.016f
        }
        var at = 0
        for (a in 0 until count) {
            var linked = 0
            for (b in a + 1 until count) {
                if (linked >= 2) break
                val dx = x[a] - x[b]
                val dy = y[a] - y[b]
                if (dx * dx + dy * dy < 0.011f) {
                    links[at++] = a
                    links[at++] = b
                    linked++
                }
            }
        }
        // Anything the loop did not fill stays a self-link, which draws nothing.
        while (at < links.size) {
            links[at++] = 0
        }
    }

    fun draw(
        scope: androidx.compose.ui.graphics.drawscope.DrawScope,
        time: Float,
        focus: Offset,
        shade: Brush,
        activePulse: Boolean,
    ) {
        with(scope) {
            val w = size.width
            val h = size.height
            drawCircle(brush = shade, radius = w * 0.34f, center = focus)
            // Links first, under the stars.
            var i = 0
            while (i < links.size) {
                val a = links[i]
                val b = links[i + 1]
                i += 2
                if (a == b) continue
                val ax = (x[a] + sin(time * speed[a] + phase[a]) * sway[a]) * w
                val ay = (y[a] + cos(time * speed[a] * 0.8f + phase[a]) * sway[a]) * h
                val bx = (x[b] + sin(time * speed[b] + phase[b]) * sway[b]) * w
                val by = (y[b] + cos(time * speed[b] * 0.8f + phase[b]) * sway[b]) * h
                val pulse = 0.5f + 0.5f * sin(time * 0.6f + phase[a])
                drawLine(
                    color = Color.White.copy(alpha = 0.05f + 0.06f * pulse),
                    start = Offset(ax, ay),
                    end = Offset(bx, by),
                    strokeWidth = 1f,
                )
            }
            for (s in 0 until count) {
                val px = (x[s] + sin(time * speed[s] + phase[s]) * sway[s]) * w
                val py = (y[s] + cos(time * speed[s] * 0.8f + phase[s]) * sway[s]) * h
                val twinkle = 0.7f + 0.3f * sin(time * 0.9f + phase[s] * 3f)
                // With a word in flight the sky comes up a little, so the
                // constellation answers the song without flashing.
                val lit = if (activePulse) 1f else 0.82f
                val alpha = (brightness[s] * twinkle * lit).coerceIn(0f, 1f)
                drawCircle(
                    color = Color.White.copy(alpha = alpha),
                    radius = radius[s] * 1.4f,
                    center = Offset(px, py),
                )
                if (radius[s] > 1.5f) {
                    drawCircle(
                        color = ConstellationGold.copy(alpha = alpha * 0.12f),
                        radius = radius[s] * 4.5f,
                        center = Offset(px, py),
                    )
                }
            }
        }
    }

    /**
     * Where a word that is not being sung sits, as a fraction of the screen
     * from the sung word's own place: an ellipse around it, one angle per
     * word, nudged by the word's own seed so two lines never stack the same.
     */
    fun anchorFor(word: StarWord, index: Int, activeIndex: Int): Pair<Float, Float> {
        val random = Random(word.startMs.toInt() xor (index * 0x9E3779B1.toInt()))
        // Out to either side of the sung word, further for the words further
        // from it, with the height scattered so a line rings the word being
        // sung instead of sitting in a row beside it.
        val side = if (index < activeIndex) -1f else 1f
        val steps = kotlin.math.abs(index - activeIndex)
        return Pair(
            (side * (0.11f + 0.055f * steps) * (0.85f + 0.4f * random.nextFloat())).coerceIn(-0.44f, 0.44f),
            ((random.nextFloat() - 0.5f) * (0.30f + 0.06f * steps)).coerceIn(-0.34f, 0.34f),
        )
    }
}

/** A four-point sparkle: the little star the reference video puts beside the word. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.sparkle(center: Offset, size: Float, time: Float) {
    val breath = 0.75f + 0.25f * sin(time * 1.6f)
    val arm = size * breath
    val color = ConstellationGold.copy(alpha = 0.85f)
    drawLine(color, Offset(center.x - arm, center.y), Offset(center.x + arm, center.y), strokeWidth = 1.6f)
    drawLine(color, Offset(center.x, center.y - arm * 1.4f), Offset(center.x, center.y + arm * 1.4f), strokeWidth = 1.6f)
    drawCircle(color.copy(alpha = 0.22f), radius = arm * 1.5f, center = center)
}

/** Scales what is drawn about [pivot], for the sung word's landing. */
private inline fun androidx.compose.ui.graphics.drawscope.DrawScope.scale(
    factor: Float,
    pivot: Offset,
    block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit,
) {
    if (factor == 1f) {
        block()
        return
    }
    androidx.compose.ui.graphics.drawscope.scale(
        scaleX = factor,
        scaleY = factor,
        pivot = pivot,
    ) { block() }
}
