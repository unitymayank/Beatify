package com.music.bitchord.ui.tv

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.ui.player.rememberLightDeck
import com.music.bitchord.ui.theme.BitChordTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the Light theme's player deck to PNGs: the panel under the sleeve, its
 * gradient, its scrim and the ink it chooses, in the three cases that matter.
 *
 * This is the production rememberLightDeck - the same call the player makes -
 * handed a palette instead of having to find one. The text and rows are laid out
 * here at the alphas the player draws them (title at full ink, artist and
 * timestamps at 0.55, the footer at 0.85), so the picture shows what the ink does
 * over each panel rather than the panel alone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TvPreviewTestApp::class, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneLightPreviewTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("tv/build/previews").let {
        if (it.exists() || it.parentFile?.exists() == true) it else File("build/previews")
    }

    /** The Light theme's page surface, which the deck is mixed towards. */
    private val surface = Color(0xFFFDFBFF)

    private fun save(name: String) {
        composeRule.mainClock.autoAdvance = false
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        val activity = composeRule.activity
        activity.window.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(android.graphics.Color.WHITE),
        )
        val root = activity.window.decorView
        val bitmap = android.graphics.Bitmap.createBitmap(
            root.width,
            root.height,
            android.graphics.Bitmap.Config.ARGB_8888,
        )
        root.draw(android.graphics.Canvas(bitmap))
        outDir.mkdirs()
        FileOutputStream(File(outDir, "$name.png")).use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun renderDeck(name: String, palette: List<Color>) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            BitChordTheme(darkTheme = false) {
                val deck = rememberLightDeck(palette, surface)
                Box(Modifier.fillMaxSize().background(deck.brush)) {
                    Box(Modifier.fillMaxSize().background(deck.scrim))
                    Column(Modifier.fillMaxWidth().padding(24.dp)) {
                        Spacer(Modifier.height(340.dp))
                        Text(
                            "Bad Habit",
                            color = deck.ink,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Steve Lacy",
                            color = deck.ink.copy(alpha = 0.55f),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.height(30.dp))
                        Text(
                            "Kinda mad that I didn't take a stab at it",
                            color = deck.ink,
                            fontSize = 16.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth()) {
                            Text("0:35", color = deck.ink.copy(alpha = 0.55f), fontSize = 13.sp)
                            Spacer(Modifier.weight(1f))
                            Text("3:52", color = deck.ink.copy(alpha = 0.55f), fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(48.dp))
                        Text("Volume", color = deck.ink.copy(alpha = 0.55f), fontSize = 14.sp)
                        Spacer(Modifier.height(10.dp))
                        Text("Dev's Phone", color = deck.ink.copy(alpha = 0.85f), fontSize = 14.sp)
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        save(name)
    }

    /** A loud, saturated sleeve: orange into magenta into navy. */
    @Test
    fun lightOverColourfulCover() = renderDeck(
        "phone_light_colourful",
        listOf(Color(0xFFE8590C), Color(0xFF9C1F60), Color(0xFF1B2A6B)),
    )

    /** A sleeve that is almost the page colour itself. */
    @Test
    fun lightOverPaleCover() = renderDeck(
        "phone_light_pale",
        listOf(Color(0xFFF4F1EA), Color(0xFFE3E7EC), Color(0xFFFAF7F2)),
    )

    /** No artwork at all: no palette, so the deck paints the neutral light fallback. */
    @Test
    fun lightWithNoArtwork() = renderDeck("phone_light_no_art", emptyList())
}
