package com.music.bitchord.ui.tv

import android.content.Context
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
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.player.PlayerActionRow
import com.music.bitchord.ui.player.PlayerHost
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.ui.player.VolumeRow
import com.music.bitchord.ui.theme.BitChordTheme
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.FileOutputStream
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the player's bottom cluster — the volume bar and the action pill — to
 * PNGs, once with repeat off and once with it on.
 *
 * Both pieces are the production composables the player draws, handed a level
 * and a repeat state instead of a player. The backdrop is the purple the phone
 * was showing when Dev asked for this, so the white chrome reads as it does on
 * his screen, and the pill's party button is off because his is off.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TvPreviewTestApp::class, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerActionRowPreviewTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("tv/build/previews").let {
        if (it.exists() || it.parentFile?.exists() == true) it else File("build/previews")
    }

    @Before
    fun setUp() {
        val context: Context = RuntimeEnvironment.getApplication()
        AppSettings.init(context, AuthStore(context))
        val host = mockk<PlayerHost>(relaxed = true)
        every { host.settings } returns PreviewPlayerSettings(listenTogetherButton = false)
        PlayerPlatform.install(host)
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

    private fun render(name: String, repeatOne: Boolean) {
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
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                        Spacer(Modifier.height(120.dp))
                        VolumeRow(
                            value = { 0.62f },
                            onValueChange = {},
                            onValueChangeFinished = {},
                        )
                        Spacer(Modifier.height(6.dp))
                        PlayerActionRow(
                            lyricsOpen = false,
                            queueOpen = false,
                            repeatOne = repeatOne,
                            onToggleLyrics = {},
                            onToggleQueue = {},
                            onToggleRepeatOne = {},
                            onOpenOutput = {},
                            onListenTogether = {},
                            onOpenListenTogetherMembers = {},
                        )
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()
        save(name)
    }

    @Test
    fun repeatOff() = render("player_action_row_repeat_off", repeatOne = false)

    @Test
    fun repeatOn() = render("player_action_row_repeat_on", repeatOne = true)
}
