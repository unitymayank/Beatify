package com.music.bitchord.ui.tv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.settings.LastPlayerScreen
import com.music.bitchord.data.settings.MixBlend
import com.music.bitchord.data.settings.MixTransitionView
import com.music.bitchord.data.settings.PlayerTheme
import com.music.bitchord.data.settings.SmartAnalysis
import com.music.bitchord.data.settings.TransitionWindow
import com.music.bitchord.data.settings.ThemeMode
import com.music.bitchord.data.settings.TvSettings
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.data.settings.LibrarySort
import com.music.bitchord.ui.AppUi
import com.music.bitchord.ui.AppUiHost
import com.music.bitchord.ui.LyricsProviderState
import com.music.bitchord.ui.player.NowPlayingScreen
import com.music.bitchord.ui.player.PlayerHost
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.playback.AutoMixVisualState
import com.music.bitchord.ui.player.CastUi
import com.music.bitchord.ui.player.MusicVideoQualityUi
import com.music.bitchord.ui.player.OutputFormatUi
import com.music.bitchord.ui.player.PartyUi
import com.music.bitchord.ui.player.SystemVolume
import com.music.bitchord.ui.player.PlayerSettingsSource
import com.music.bitchord.ui.player.WatchOutputUi
import com.music.bitchord.ui.theme.BitChordTheme
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = TvPreviewTestApp::class, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneLightPreviewTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    companion object {
        private val outDir = File("tv/build/previews").let {
            if (it.exists() || it.parentFile?.exists() == true) it else File("build/previews")
        }
        private var appReady = false

        /** A loud, saturated sleeve: orange into magenta into navy. */
        private val COLOURFUL_COVER = intArrayOf(0xFFE8590C.toInt(), 0xFF9C1F60.toInt(), 0xFF1B2A6B.toInt())

        /** A sleeve that is almost the page colour itself. */
        private val PALE_COVER = intArrayOf(0xFFF4F1EA.toInt(), 0xFFE3E7EC.toInt(), 0xFFFAF7F2.toInt())

        fun setUpApp() {
            val context = RuntimeEnvironment.getApplication()
            TvSettings.init(context.getSharedPreferences("tv_settings_preview", android.content.Context.MODE_PRIVATE))
            AppSettings.init(context, AuthStore(context))
            AppSettings.animatedCanvas.value = false
            // The player reads the app's own theme, not just the MaterialTheme wrapper.
            AppSettings.themeMode.value = ThemeMode.LIGHT
            val host = mockk<PlayerHost>(relaxed = true)
            every { host.settings } returns PhonePreviewSettings()
            // A relaxed mock answers a bare Object to these, and the player casts
            // what it gets: the party state, the output format and the volume all
            // need real flows behind them.
            every { host.party } returns MutableStateFlow(PartyUi())
            every { host.outputFormat } returns MutableStateFlow(OutputFormatUi())
            every { host.volume } returns PhonePreviewVolume()
            every { host.autoMixVisualState } returns MutableStateFlow<AutoMixVisualState?>(null)
            every { host.castState } returns MutableStateFlow(CastUi())
            every { host.watchOutput } returns MutableStateFlow(WatchOutputUi())
            every { host.musicVideoAspect } returns MutableStateFlow(1f)
            every { host.musicVideoQuality } returns MutableStateFlow(MusicVideoQualityUi())
            PlayerPlatform.install(host)
            // AppUi is installed beside PlayerPlatform at start; the player's queue reads it.
            val appUi = mockk<AppUiHost>(relaxed = true)
            every { appUi.swipeToPlayNext } returns MutableStateFlow(false)
            every { appUi.pinnedPlaylists } returns MutableStateFlow(emptyList<String>())
            every { appUi.librarySort } returns MutableStateFlow(LibrarySort.DEFAULT)
            AppUi.install(appUi)
            SingletonImageLoader.setSafe { ctx ->
                ImageLoader.Builder(ctx)
                    .components {
                        add(Fetcher.Factory<Any> { data, _, _ ->
                            // Which sleeve was asked for: the cases use distinct URLs so
                            // Coil's memory cache cannot hand one case another's cover.
                            val pale = data.toString().contains("pale")
                            Fetcher {
                                ImageFetchResult(
                                    generatedCover(pale).asImage(),
                                    false,
                                    coil3.decode.DataSource.MEMORY,
                                )
                            }
                        })
                    }
                    .build()
            }
            outDir.mkdirs()
            appReady = true
        }

        private fun generatedCover(pale: Boolean = false): Bitmap {
            val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(
                0f, 0f, 512f, 512f,
                if (pale) PALE_COVER else COLOURFUL_COVER,
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, 512f, 512f, paint)
            return bmp
        }

        private val song = Song(
            videoId = "previewSong1",
            title = "Bad Habit",
            artist = "Steve Lacy",
            thumbnailUrl = "https://example.invalid/cover1.jpg",
            durationText = "3:52",
            albumName = "Gemini Rights",
        )

        private val lyrics: List<LyricLine> = listOf(
            "Kinda mad that I didn't take a stab at it",
            "Thought you were too good for me, my dear",
            "Never gave me time of day, my dear",
            "It's okay, things happen for a reason",
        ).mapIndexed { i, line -> LyricLine(timeMs = 35_000L + i * 4_000L, text = line) }

        private fun position(): PlaybackPosition {
            val p = PlaybackPosition()
            p.report(35_000L, isPlaying = false)
            return p
        }
    }

    @Before
    fun setUp() {
        if (!appReady) setUpApp()
    }

    private fun save(name: String) {
        // Let the artwork palette and the deck's crossfade settle before the
        // capture: with a frozen clock the deck never paints and the frame is
        // the old flat panel.
        composeRule.mainClock.autoAdvance = true
        composeRule.mainClock.advanceTimeBy(2_000L)
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        // This test's own activity: the rule provides it, so each case draws its own
        // window instead of whichever one the app happened to resume first.
        val activity = composeRule.activity
        activity.window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.WHITE))
        val root = activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream(File(outDir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun render(name: String, art: Song = song) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            BitChordTheme(darkTheme = false) {
                NowPlayingScreen(
                    song = art,
                    isPlaying = false,
                    isLoading = false,
                    position = position(),
                    durationMs = 232_000L,
                    audioVersionSwitching = false,
                    qualityUpgraded = false,
                    queue = listOf(song),
                    queueIndex = 0,
                    hasPrevious = false,
                    hasNext = false,
                    repeatMode = 0,
                    shuffleEnabled = false,
                    autoplayEnabled = true,
                    signedIn = true,
                    accountName = "Dev Anuragi",
                    likeStatus = LikeStatus.INDIFFERENT,
                    onToggleLike = {},
                    onPlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    previousRestarts = { false },
                    currentPlaybackSong = { song },
                    onBlockedControl = {},
                    onSeek = {},
                    onSeekFraction = {},
                    onToggleShuffle = {},
                    onCycleRepeat = {},
                    onToggleAutoplay = {},
                    onJumpTo = {},
                    onRemoveFromQueue = {},
                    onMoveInQueue = { _, _ -> },
                    onClearQueue = {},
                    onOpenMenu = {},
                    onOpenAlbum = {},
                    onOpenArtist = { _, _ -> },
                    onOpenPlaybackSource = {},
                    onListenTogether = {},
                    lyrics = lyrics,
                    lyricsSource = LyricsSource.entries.first(),
                    lyricsProviderStates = emptyMap<LyricsSource, LyricsProviderState>(),
                    onSelectLyricsProvider = {},
                    lyricsUnavailable = false,
                    lyricsOffsetOpen = false,
                    onDismissLyricsOffset = {},
                    windowWidth = 411.dp,
                    windowHeight = 891.dp,
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(2_500L)
        save(name)
    }

    @Test
    fun lightOverColourfulCover() {
        render("phone_light_colourful", art = song.copy(thumbnailUrl = "https://example.invalid/cover-colourful.jpg"))
    }

    @Test
    fun lightOverPaleCover() {
        render("phone_light_pale", art = song.copy(thumbnailUrl = "https://example.invalid/cover-pale.jpg"))
    }

    /** No artwork at all: the deck has no palette, so it falls back. */
    @Test
    fun lightWithNoArtwork() {
        render("phone_light_no_art", art = song.copy(thumbnailUrl = null))
    }
}

private class PhonePreviewSettings : PlayerSettingsSource {
    override val animatedCanvas = MutableStateFlow(false)
    override val audioQualityCellular = MutableStateFlow(AudioQuality.HIGH)
    override val audioQualityWifi = MutableStateFlow(AudioQuality.HIGH)
    override val canvasOverCellular = MutableStateFlow(true)
    // Off: with the sleeve filling the screen the deck is not the backdrop at all,
    // and the panel under the sleeve is what Dev photographed.
    override val fullBleedArtwork = MutableStateFlow(false)
    override val showTotalDuration = MutableStateFlow(true)
    override val hideSongStatus = MutableStateFlow(false)
    override val hideLyricsPreview = MutableStateFlow(false)
    override val showQueueHistory = MutableStateFlow(true)
    override val hideVolumeBar = MutableStateFlow(false)
    override val hideStatusBar = MutableStateFlow(false)
    override val lastPlayerScreen = MutableStateFlow(LastPlayerScreen.MAIN)
    override val playerTheme = MutableStateFlow(PlayerTheme.DEFAULT)
    override val lyricsBlur = MutableStateFlow(true)
    override val lyricsOffsetMs = MutableStateFlow(0)
    override val lyricsSourceOrder = MutableStateFlow(LyricsSource.entries.toList())
    override val meteredConnection = MutableStateFlow<Boolean?>(null)
    override val streamCeilingOverride = MutableStateFlow<AudioQuality?>(null)
    override val preferUsbDac = MutableStateFlow(false)
    override val disableSpotifyCanvas = MutableStateFlow(false)
    override val prioritizeSpotifyCanvas = MutableStateFlow(false)
    override val reduceAnimation = MutableStateFlow(false)
    // Frost stays off in the render: the host is a relaxed mock, so the
    // player's @Composable rememberPlayerFrost() hands back a bare Object and
    // casting it to a Modifier throws. The light deck paints itself, so the
    // panel under test looks the same with frost off.
    override val reduceDynamicBlur = MutableStateFlow(true)
    // On: with the artwork backdrop on, the sleeve fills the screen and the deck is
    // never the backdrop. Off it, the panel under the sleeve is what Dev photographed.
    override val disableBlendEffects = MutableStateFlow(true)
    override val showNerdStats = MutableStateFlow(false)
    override val showBestPart = MutableStateFlow(true)
    override val showListenTogetherButton = MutableStateFlow(true)
    override val smartAnalysis = MutableStateFlow(SmartAnalysis())
    override val automixDetail = MutableStateFlow<String?>(null)
    override val smartFadeEnabled = MutableStateFlow(false)
    override val smartMixInProgress = MutableStateFlow(false)
    override val smartMixBlend = MutableStateFlow<MixBlend?>(null)
    override val smartMixView = MutableStateFlow<MixTransitionView?>(null)
    override val smartMixProgress = MutableStateFlow(0f)
    override val smartMixPreview = MutableStateFlow<MixTransitionView?>(null)
    override val smartTransitionWindow = MutableStateFlow<TransitionWindow?>(null)
    override val spotifyCanvasAutoHide = MutableStateFlow(false)
    override val syncedLyrics = MutableStateFlow(true)
    override val translationLanguage = MutableStateFlow("en")
    override val versionAlignmentInProgress = MutableStateFlow(false)

    override fun setLastPlayerScreen(value: LastPlayerScreen) = Unit
    override fun setLyricsOffsetMs(value: Int) = Unit
    override fun setMixViewOpen(open: Boolean) = Unit
}

/** A fixed media volume for the previews: no hardware, nothing to refresh. */
private class PhonePreviewVolume : SystemVolume {
    override val level = MutableStateFlow(0.6f)
    override fun set(level: Float) = Unit
    override fun refresh() = Unit
}
