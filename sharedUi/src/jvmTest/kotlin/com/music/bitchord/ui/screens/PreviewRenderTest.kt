package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.ShelfItem
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

@OptIn(ExperimentalComposeUiApi::class)
class PreviewRenderTest {
    private val dir = File("src/commonMain/composeResources/font")
    private fun fam(f: String, vararg w: FontWeight) = FontFamily(w.map { Font(File(dir, f), it) })
    private val grotesk = fam("space_grotesk.ttf", FontWeight.Bold)
    private val sans = fam("instrument_sans.ttf", FontWeight.Normal)
    private val mono = fam("space_mono_regular.ttf", FontWeight.Normal)

    private val typo = Typography(
        displayMedium = TextStyle(fontFamily = grotesk, fontWeight = FontWeight.Bold, fontSize = 45.sp),
        headlineSmall = TextStyle(fontFamily = grotesk, fontWeight = FontWeight.Bold, fontSize = 24.sp),
        titleLarge = TextStyle(fontFamily = grotesk, fontWeight = FontWeight.Bold, fontSize = 22.sp),
        bodyLarge = TextStyle(fontFamily = sans, fontSize = 16.sp),
        bodyMedium = TextStyle(fontFamily = sans, fontSize = 14.sp),
        labelSmall = TextStyle(fontFamily = mono, fontSize = 11.sp),
    )

    private fun render(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        val scene = ImageComposeScene(780, 1688, Density(2f)) {
            MaterialTheme(colorScheme = darkColorScheme(background = Color.Black, surface = Color.Black, onBackground = Color.White, onSurface = Color.White), typography = typo) {
                Column(Modifier.fillMaxSize().background(Color.Black)) { content() }
            }
        }
        val img = scene.render()
        File("/tmp/preview-$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        scene.close()
    }

    @Test fun home() = render("home") {
        BeatifyGreeting()
        BeatifyHomeTop(
            listOf(
                ShelfItem("Nightcall", "Kavinsky \u00B7 OutRun", null, "x", null),
                ShelfItem("Your Daily Mix", "Mixed for you", null, "y", null),
                ShelfItem("a", "b", null, "z", null),
            ),
        ) {}
    }
}
