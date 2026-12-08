package com.music.bitchord.ui.tv

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.Account
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.TvSettings
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.player.PlayerHost
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.playback.PlayerState
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.tv.player.TvNowPlayingScreen
import com.music.bitchord.ui.tv.screens.TvHomeScreen
import com.music.bitchord.ui.tv.screens.TvSettingsScreen
import com.music.bitchord.ui.tv.theme.BitChordTvTheme
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.robolectric.RuntimeEnvironment
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Bare application for the previews: none of the real app's startup work runs. */
class TvPreviewTestApp : Application()

/**
 * Renders the real TV screens to PNGs, for previewing the TV build without a TV.
 *
 * Everything on screen is the production composable; what is faked is the data
 * behind it: the view model's flows are stubs with sample content, and every
 * image request resolves to one generated bitmap (there is no network in a
 * test). Canvas/video artwork is disabled because it would need the network.
 * PNGs land in tv/build/previews/.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TvPreviewTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvPreviewScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var currentActivity: Activity? = null

    @Before
    fun setUp() {
        if (!appReady) setUpApp()
        val app = RuntimeEnvironment.getApplication<Application>()
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) { currentActivity = activity }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    companion object {
        private val outDir = File("tv/build/previews").let {
            if (it.exists() || it.parentFile?.exists() == true) it else File("build/previews")
        }
        private var appReady = false

        fun setUpApp() {
            val context: Context = RuntimeEnvironment.getApplication()
            TvSettings.init(context.getSharedPreferences("tv_settings_preview", Context.MODE_PRIVATE))
            AppSettings.init(context, AuthStore(context))
            // The looping video artwork needs the network; a render has none.
            AppSettings.animatedCanvas.value = false
            // The player backdrop reads host settings; a relaxed stub answers them.
            PlayerPlatform.install(mockk<PlayerHost>(relaxed = true))
            // Every artwork request answers with one generated cover.
            SingletonImageLoader.setSafe { ctx ->
                ImageLoader.Builder(ctx)
                    .components {

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.Account
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.TvSettings
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.player.PlayerHost
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.playback.PlayerState
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.tv.player.TvNowPlayingScreen
import com.music.bitchord.ui.tv.screens.TvHomeScreen
import com.music.bitchord.ui.tv.screens.TvSettingsScreen
import com.music.bitchord.ui.tv.theme.BitChordTvTheme
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.robolectric.RuntimeEnvironment
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Bare application for the previews: none of the real app's startup work runs. */
class TvPreviewTestApp : Application()

/**
 * Renders the real TV screens to PNGs, for previewing the TV build without a TV.
 *
 * Everything on screen is the production composable; what is faked is the data
 * behind it: the view model's flows are stubs with sample content, and every
 * image request resolves to one generated bitmap (there is no network in a
 * test). Canvas/video artwork is disabled because it would need the network.
 * PNGs land in tv/build/previews/.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TvPreviewTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvPreviewScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var currentActivity: Activity? = null

    @Before
    fun setUp() {
        if (!appReady) setUpApp()
        val app = RuntimeEnvironment.getApplication()
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) { currentActivity = activity }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    companion object {
        private val outDir = File("tv/build/previews").let {
            if (it.exists() || it.parentFile?.exists() == true) it else File("build/previews")
        }
        private var appReady = false

        fun setUpApp() {
            val context: Context = RuntimeEnvironment.getApplication()
            TvSettings.init(context.getSharedPreferences("tv_settings_preview", Context.MODE_PRIVATE))
            AppSettings.init(context, AuthStore(context))
            // The looping video artwork needs the network; a render has none.
            AppSettings.animatedCanvas.value = false
            // The player backdrop reads host settings; a relaxed stub answers them.
            PlayerPlatform.install(mockk<PlayerHost>(relaxed = true))
            // Every artwork request answers with one generated cover.
            SingletonImageLoader.setSafe { ctx ->
                ImageLoader.Builder(ctx)
                    .components {
                        add(Fetcher.Factory<Any> { _, _, _ ->
                            Fetcher { ImageFetchResult(generatedCover().asImage(), false, coil3.decode.DataSource.MEMORY) }
                        })
                    }
                    .build()
            }
            outDir.mkdirs()
            appReady = true
        }

        private fun generatedCover(): Bitmap {
            val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(
                0f, 0f, 512f, 512f,
                intArrayOf(0xFFE8590C.toInt(), 0xFF9C1F60.toInt(), 0xFF1B2A6B.toInt()),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, 512f, 512f, paint)
            paint.shader = null
            paint.color = 0x33FFFFFF
            canvas.drawCircle(360f, 150f, 120f, paint)
            paint.color = 0x22FFFFFF
            canvas.drawCircle(140f, 400f, 160f, paint)
            return bmp
        }

        private val sampleSong = Song(
            videoId = "previewSong1",
            title = "A Sky Full of Stars",
            artist = "Coldplay",
            thumbnailUrl = "https://example.invalid/cover1.jpg",
            durationText = "4:29",
            albumName = "Ghost Stories",
        )

        private val sampleLyrics: List<LyricLine> = listOf(
            "'Cause you're a sky, 'cause you're a sky full of stars",
            "I'm gonna give you my heart",
            "'Cause you're a sky, 'cause you're a sky full of stars",
            "'Cause you light up the path",
            "I don't care, go on and tear me apart",
            "I don't care if you do, ooh-ooh, ooh",
            "'Cause in a sky, 'cause in a sky full of stars",
            "I think I saw you",
        ).mapIndexed { i, line -> LyricLine(timeMs = 40_000L + i * 5_000L, text = line) }

        private fun shelfSong(i: Int, title: String, artist: String): ShelfItem = ShelfItem(
            title = title,
            subtitle = artist,
            thumbnailUrl = "https://example.invalid/shelf$i.jpg",
            videoId = "shelfSong$i",
            browseId = null,
        )

        private val sampleShelves = listOf(
            HomeShelf(
                title = "Listen again",
                subtitle = "Music you have had on repeat",
                items = listOf(
                    shelfSong(1, "Blinding Lights", "The Weeknd"),
                    shelfSong(2, "Levitating", "Dua Lipa"),
                    shelfSong(3, "Starboy", "The Weeknd"),
                    shelfSong(4, "Peaches", "Justin Bieber"),
                    shelfSong(5, "Heat Waves", "Glass Animals"),
                    shelfSong(6, "As It Was", "Harry Styles"),
                ),
                layout = ShelfLayout.CARDS,
            ),
            HomeShelf(
                title = "Quick picks",
                subtitle = "Start radio from a song",
                items = listOf(
                    shelfSong(7, "A Sky Full of Stars", "Coldplay"),
                    shelfSong(8, "Midnight City", "M83"),
                    shelfSong(9, "Sunflower", "Post Malone"),
                    shelfSong(10, "Shape of You", "Ed Sheeran"),
                ),
                layout = ShelfLayout.LIST,
            ),
        )

        private fun stubViewModel(): MainViewModel = mockk(relaxed = true) {
            every { signedIn } returns MutableStateFlow(true)
            every { account } returns MutableStateFlow(Account("Dev Anuragi", "dev@example.com", null))
            every { home } returns MutableStateFlow(UiState.Success(sampleShelves))
            every { homeLoadingMore } returns MutableStateFlow(false)
            every { lyrics } returns MutableStateFlow(sampleLyrics)
            every { lyricsChecked } returns MutableStateFlow(true)
        }

        private fun playerState(playing: Boolean): PlayerState {
            val position = PlaybackPosition()
            position.report(92_000L, isPlaying = playing)
            return PlayerState(
                song = sampleSong,
                isPlaying = playing,
                position = position,
                durationMs = 269_000L,
            )
        }
    }

    private fun save(name: String) {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        val root = requireNotNull(currentActivity) { "no resumed activity" }.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream(File(outDir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    fun settings() {
        val vm = stubViewModel()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            BitChordTvTheme {
                TvSettingsScreen(viewModel = vm, onOpenAccount = {}, onRunSetupAgain = {})
            }
        }
        composeRule.mainClock.advanceTimeBy(2_000L)
        save("settings")
    }

    @Test
    fun home() {
        val vm = stubViewModel()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            BitChordTvTheme {
                TvHomeScreen(
                    viewModel = vm,
                    mediaController = null,
                    onNavigateToDetail = { _, _, _, _, _ -> },
                    onNavigateToNowPlaying = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(2_000L)
        save("home")
    }

    @Test
    fun nowPlaying() {
        val vm = stubViewModel()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            BitChordTvTheme {
                TvNowPlayingScreen(
                    viewModel = vm,
                    mediaController = null,
                    playerState = playerState(playing = false),
                    onBack = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(2_000L)
        save("now_playing")
    }

    /**
     * The player once the remote has been left alone: the transport steps away
     * and the artwork and lyrics take the screen. The app only does this while
     * music is playing, and the test clock runs past the idle timeout.
     */
    @Test
    fun fullScreen() {
        val vm = stubViewModel()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            BitChordTvTheme {
                TvNowPlayingScreen(
                    viewModel = vm,
                    mediaController = null,
                    playerState = playerState(playing = true),
                    onBack = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(12_000L)
        save("full_screen")
    }
}
