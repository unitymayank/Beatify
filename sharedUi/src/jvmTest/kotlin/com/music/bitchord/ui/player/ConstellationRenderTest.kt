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
import kotlin.test.Test
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image as SkiaImage

/**
 * Stills of the Constellation mode, rendered off-device so the composition can
 * be looked at without a phone: the stage itself over a real sleeve, at three
 * different words of the same line, so the sung word can be seen moving from
 * its own star to the next one. PNGs land in $CONSTELLATION_OUT, or /tmp when
 * it is not set.
 */
@OptIn(ExperimentalComposeUiApi::class)
class ConstellationRenderTest {

    private val outDir = File(System.getenv("CONSTELLATION_OUT") ?: "/tmp").apply { mkdirs() }

    /** The sleeve the reference video uses, cropped square: a real cover with a subject in it. */
    private val cover: ImageBitmap? = File("src/jvmTest/resources/cover.png")
        .takeIf { it.exists() }
        ?.let { SkiaImage.makeFromEncoded(it.readBytes()).toComposeImageBitmap() }

    private val line = listOf(
        LyricLine(
            timeMs = 12_000L,
            text = "the shape of the night before",
            words = listOf(
                LyricWord(12_000L, 12_300L, "the"),
                LyricWord(12_300L, 12_900L, "shape"),
                LyricWord(12_900L, 13_100L, "of"),
                LyricWord(13_100L, 13_300L, "the"),
                LyricWord(13_300L, 13_900L, "night"),
                LyricWord(13_900L, 14_500L, "before"),
            ),
        ),
    )

    private fun render(name: String, active: Int, drift: Float) {
        val words = constellationWords(line)
        val scene = ImageComposeScene(2400, 1080, Density(2f)) {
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
                        position = { 13_000L },
                        drift = { drift },
                        seed = 7,
                        tier = 0,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        val image = scene.render()
        File(outDir, "constellation-$name.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        scene.close()
    }

    @Test
    fun firstWord() = render("1-the", active = 0, drift = 3.4f)

    @Test
    fun middleWord() = render("2-night", active = 4, drift = 7.1f)

    @Test
    fun lastWord() = render("3-before", active = 5, drift = 11.2f)
}
