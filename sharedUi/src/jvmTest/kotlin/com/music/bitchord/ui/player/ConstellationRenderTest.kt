package com.music.bitchord.ui.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricWord
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image as SkiaImage

/**
 * Stills and a short sequence of the Constellation mode, rendered off-device so
 * the composition can be looked at without a phone: the stage itself over a real
 * sleeve, at three different words of the same line, plus every frame of a three
 * second stretch so the motion can be seen and not only described. PNGs land in
 * $CONSTELLATION_OUT, or /tmp when it is not set.
 */
@OptIn(ExperimentalComposeUiApi::class)
class ConstellationRenderTest {

    private val outDir = File(System.getenv("CONSTELLATION_OUT") ?: "/tmp").apply { mkdirs() }

    /** The sleeve the reference video uses, cropped square: a real cover with a subject in it. */
    private val cover: ImageBitmap? = File("src/jvmTest/resources/cover.png")
        .takeIf { it.exists() }
        ?.let { SkiaImage.makeFromEncoded(it.readBytes()).toComposeImageBitmap() }

    private fun lineAt(startMs: Long, text: String, words: List<String>): LyricLine {
        var at = startMs
        val spans = words.map { word ->
            val span = LyricWord(at, at + 400L, word)
            at += if (word.length > 5) 550L else 420L
            span
        }
        return LyricLine(timeMs = startMs, text = text, words = spans)
    }

    private val lines = listOf(
        lineAt(
            12_000L,
            "and every star between us fell asleep inside the shape of the night before",
            listOf("and", "every", "star", "between", "us", "fell", "asleep", "inside", "the", "shape", "of", "the", "night", "before"),
        ),
        lineAt(
            24_000L,
            "the constellation wanders over everything we never said aloud",
            listOf("the", "constellation", "wanders", "over", "everything", "we", "never", "said", "aloud"),
        ),
        lineAt(
            36_000L,
            "count the lights that carry us home",
            listOf("count", "the", "lights", "that", "carry", "us", "home"),
        ),
    )

    private val line = lines

    /**
     * One frame at [positionMs], with everything the screen derives from the
     * clock: the word being sung, the glide to it, the fade of the line and the
     * drift of the map. The same clock a phone would use.
     */
    private fun renderAt(
        words: List<ConstellationWord>,
        positionMs: Long,
        file: File,
        width: Int = 2400,
        height: Int = 1080,
    ) {
        val active = activeWordAt(words, positionMs)
        val drift = positionMs / 1000f
        val scene = ImageComposeScene(width, height, Density(2f)) {
            MaterialTheme(colorScheme = darkColorScheme(background = Color.Black)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF07130F))) {
                    cover?.let {
                        Image(
                            bitmap = it,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    // The same vignette the player lays over the sleeve.
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.radialGradient(
                                0f to Color.Transparent,
                                0.55f to Color(0x2E021412),
                                1f to Color(0x9E020C0AL),
                            ),
                        ),
                    )
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0f to Color(0x33071612),
                                0.45f to Color.Transparent,
                                1f to Color(0x59020C0AL),
                            ),
                        ),
                    )
                    ConstellationStage(
                        words = words,
                        active = active,
                        position = { positionMs },
                        drift = { drift },
                        seed = 7,
                        tier = 0,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        val image = scene.render()
        file.parentFile?.mkdirs()
        file.writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        scene.close()
    }

    /** Every pair of label boxes on screen at the same time that intersect. */
    private fun overlaps(): List<String> {
        val probe = ConstellationProbe
        val found = ArrayList<String>()
        for (a in 0 until probe.count) {
            for (b in a + 1 until probe.count) {
                val dx = abs(probe.boxes[a * 4] - probe.boxes[b * 4])
                val dy = abs(probe.boxes[a * 4 + 1] - probe.boxes[b * 4 + 1])
                val needX = probe.boxes[a * 4 + 2] + probe.boxes[b * 4 + 2]
                val needY = probe.boxes[a * 4 + 3] + probe.boxes[b * 4 + 3]
                if (dx < needX && dy < needY) {
                    found.add(
                        "boxes $a/$b dx=${dx.roundToInt()} need=${needX.roundToInt()} " +
                            "dy=${dy.roundToInt()} need=${needY.roundToInt()}",
                    )
                }
            }
        }
        return found
    }

    private fun still(name: String, positionMs: Long, width: Int = 2400, height: Int = 1080) {
        ConstellationProbe.enabled = true
        renderAt(
            constellationWords(line),
            positionMs,
            File(outDir, "constellation-$name.png"),
            width,
            height,
        )
        ConstellationProbe.enabled = false
        val found = overlaps()
        println("$name: ${ConstellationProbe.count} labels, ${found.size} overlaps")
        found.forEach { println("  $it") }
    }

    @Test
    fun firstWord() = still("1-and", positionMs = 12_200L)

    @Test
    fun middleWord() = still("2-between", positionMs = 13_500L)

    @Test
    fun lastWord() = still("3-before", positionMs = 17_600L)

    /**
     * Thirty seconds of three lines, a frame every 100 ms, every frame checked
     * for two labels on top of each other, and the tally written next to the
     * frames. A clip is only worth sending if that tally is zero.
     */
    @Test
    fun sequence() {
        val words = constellationWords(line)
        val dir = File(outDir, "sequence")
        var position = 12_000L
        var index = 0
        var framesWithOverlaps = 0
        var totalOverlaps = 0
        var worst = ""
        val examples = ArrayList<String>()
        ConstellationProbe.enabled = true
        while (position <= 42_000L) {
            renderAt(words, position, File(dir, "frame-%03d.png".format(index)))
            val found = overlaps()
            if (found.isNotEmpty()) {
                framesWithOverlaps++
                totalOverlaps += found.size
                if (worst.isEmpty()) {
                    worst = "first at ${position}ms: ${found.joinToString("; ")}"
                }
                if (examples.size < 12) {
                    examples.add("${position}ms: ${found.joinToString("; ")}")
                }
            }
            position += 100L
            index++
        }
        ConstellationProbe.enabled = false
        val summary = buildString {
            appendLine("frames=$index")
            appendLine("framesWithOverlaps=$framesWithOverlaps")
            appendLine("totalOverlaps=$totalOverlaps")
            appendLine(worst)
            examples.forEach { appendLine(it) }
        }
        File(outDir, "overlaps.txt").writeText(summary)
        println(summary)
    }
}
