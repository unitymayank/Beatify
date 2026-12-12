package com.music.bitchord.ui.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.dp
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.player.PlayerHost
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.ui.tv.components.TvDialog
import com.music.bitchord.ui.tv.components.TvListRow
import com.music.bitchord.ui.tv.components.TvLockup
import com.music.bitchord.ui.tv.components.tvInitialFocus
import com.music.bitchord.ui.tv.theme.BitChordTvTheme
import com.music.bitchord.ui.theme.BitChordTheme
import io.mockk.every
import io.mockk.mockk
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The remote's OK, held and then let go, against the real row and the real menu.
 *
 * Dev's bug: holding OK on a card opens the song menu, and letting go of OK
 * closes it again before he can move into it. This drives exactly that sequence
 * on the production composables — [TvLockup] with its long click, which is the
 * modifier [com.music.bitchord.ui.tv.components.tvHoldClick] that 1.48.12
 * shipped, and [TvDialog], the Dialog the song menu really is — and then
 * asserts the menu survived the release.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = TvPreviewTestApp::class, qualifiers = "w960dp-h540dp-tvdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvHoldMenuKeyTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        val context: Context = RuntimeEnvironment.getApplication()
        AppSettings.init(context, AuthStore(context))
        val host = mockk<PlayerHost>(relaxed = true)
        every { host.settings } returns PreviewPlayerSettings(listenTogetherButton = false)
        PlayerPlatform.install(host)
    }

    private fun showCardAndMenu() {
        val open = mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            BitChordTvTheme {
                BitChordTheme(darkTheme = true) {
                    Box(Modifier.fillMaxSize()) {
                        TvLockup(
                            title = "Bad Habit",
                            subtitle = "Steve Lacy",
                            artworkUrl = null,
                            width = 200.dp,
                            onClick = { },
                            onLongClick = { open.value = true },
                        )
                        if (open.value) {
                            TvDialog(title = "Bad Habit", onDismissRequest = { open.value = false }) {
                                TvListRow(
                                    title = "Like",
                                    onClick = { },
                                    modifier = Modifier.tvInitialFocus(),
                                )
                                TvListRow(title = "Play Next", onClick = { })
                                TvListRow(title = "Add to Queue", onClick = { })
                            }
                        }
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(300L)
        // Focus through the semantics action, after first composition, so the
        // press lands on the row rather than on nothing.
        composeRule.onNode(hasClickAction())
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.onNode(hasClickAction()).assertIsFocused()
    }

    /** Down, hold past the long-press timeout, up: the menu has to still be there. */
    @Test
    fun holdingOkThenReleasingItLeavesTheMenuOpen() {
        showCardAndMenu()

        composeRule.onNode(hasClickAction()).performKeyInput { keyDown(Key.DirectionCenter) }
        composeRule.mainClock.advanceTimeBy(800L)
        composeRule.onNodeWithText("Like").assertExists()

        composeRule.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        composeRule.mainClock.advanceTimeBy(300L)

        // The bug: on the device this is where the menu goes away.
        composeRule.onNodeWithText("Like").assertExists()
    }

    /** With the menu up, the D-pad belongs to it, not to the row behind it. */
    @Test
    fun downMovesInsideTheMenuNotBehindIt() {
        showCardAndMenu()

        composeRule.onNode(hasClickAction()).performKeyInput { keyDown(Key.DirectionCenter) }
        composeRule.mainClock.advanceTimeBy(800L)
        composeRule.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.onNodeWithText("Like").assertExists()

        composeRule.onRoot().performKeyInput { keyDown(Key.DirectionDown) }
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.onRoot().performKeyInput { keyUp(Key.DirectionDown) }
        composeRule.mainClock.advanceTimeBy(200L)

        composeRule.onNodeWithText("Play Next").assertIsFocused()
    }
}
