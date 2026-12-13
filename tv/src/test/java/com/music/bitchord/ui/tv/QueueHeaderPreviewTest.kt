package com.music.bitchord.ui.tv

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.player.QueueHeaderRow
import com.music.bitchord.ui.theme.BitChordTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the queue panel's header row to PNGs, once with AutoPlay on and once
 * with it off, so the two states can be compared before any build.
 *
 * It is the production [QueueHeaderRow], handed an AutoPlay state and no-op
 * callbacks instead of a player. The backdrop is a dark artwork gradient like
 * the one the panel sits over on the phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TvPreviewTestApp::class, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QueueHeaderPreviewTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("tv/build/previews").let {
        if (it.exists() || it.parentFile?.exists() == true) it else File("build/previews")
    }

    @Before
    fun setUp() {
        TvPreviewScreenshotTest.setUpApp()
        outDir.mkdirs()
    }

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

    private fun render(name: String, autoplay: Boolean) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            BitChordTheme(darkTheme = true) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF6E3FA8), Color(0xFF2A1246)),
                            ),
                        ),
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        Spacer(Modifier.height(80.dp))
                        QueueHeaderRow(
                            selecting = false,
                            selectedCount = 0,
                            selectAllEnabled = true,
                            selectionAvailable = true,
                            controlsLocked = false,
                            autoplayEnabled = autoplay,
                            onToggleAutoplay = {},
                            onStartSelection = {},
                            onSelectAll = {},
                            onClearSelection = {},
                        )
                        Spacer(Modifier.height(40.dp))
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()
        save(name)
    }

    @Test
    fun autoplayOn() = render("queue_header_autoplay_on", autoplay = true)

    @Test
    fun autoplayOff() = render("queue_header_autoplay_off", autoplay = false)
}
