package com.example

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AudioProfileMode
import com.example.data.model.Track
import com.example.data.model.UserSettings
import com.example.ui.components.EqualizerModal
import com.example.ui.components.FullPlayerSheet
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.MinimalistHeader
import com.example.ui.components.SleepTimerModal
import com.example.ui.components.TrackCard
import com.example.ui.screens.RideModeScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.MusicPlayerViewModel
import com.example.ui.viewmodel.PlaybackRepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class Phase2SportUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val sampleTrack = Track(
        id = "p2_track_1",
        title = "Midnight Apex",
        artist = "Velocity Crew",
        album = "Street Lights",
        durationMs = 205_000L,
        integratedLufs = -16.2f,
        truePeakDbtp = -1.1f,
        loudnessAnalyzed = true
    )

    @Test
    fun `main full player displays cover title artist progress duration controls and largest play pause`() {
        var playPauseCount = 0
        var nextCount = 0
        var prevCount = 0
        var shuffleCount = 0
        var rideModeClicks = 0
        var eqClicks = 0

        composeTestRule.setContent {
            MyApplicationTheme {
                FullPlayerSheet(
                    track = sampleTrack,
                    isPlaying = true,
                    currentPositionMs = 45_000L,
                    durationMs = 205_000L,
                    orderBadge = 1,
                    totalQueueCount = 8,
                    isShuffleActive = true,
                    repeatMode = PlaybackRepeatMode.ALL,
                    currentDecibels = -3.0f,
                    isSleepTimerActive = false,
                    sleepTimerRemainingSeconds = 0L,
                    audioProfileMode = AudioProfileMode.BALANCED_PLUS,
                    onTogglePlayPause = { playPauseCount++ },
                    onPlayNext = { nextCount++ },
                    onPlayPrevious = { prevCount++ },
                    onSeekTo = {},
                    onToggleShuffle = { shuffleCount++ },
                    onReshuffle = {},
                    onCycleRepeat = {},
                    onOpenSleepTimer = {},
                    onOpenEqualizer = { eqClicks++ },
                    onEnterRideMode = { rideModeClicks++ },
                    onOpenLyrics = {},
                    onClose = {}
                )
            }
        }

        composeTestRule.onNodeWithText("SEDANG MEMUTAR").assertIsDisplayed()
        composeTestRule.onNodeWithTag("full_player_track_title").assertIsDisplayed()
        composeTestRule.onNodeWithText("Midnight Apex").assertIsDisplayed()
        composeTestRule.onNodeWithTag("full_player_scrubber").assertIsDisplayed()
        composeTestRule.onNodeWithText("3:25").assertIsDisplayed()

        // Verify Play/Pause button is strictly larger than Next/Previous buttons
        val playBounds = composeTestRule.onNodeWithTag("full_player_play_pause_btn").getBoundsInRoot()
        val nextBounds = composeTestRule.onNodeWithTag("full_player_next_btn").getBoundsInRoot()
        assertTrue(
            "Play/Pause button must be larger than Next button",
            (playBounds.right - playBounds.left) > (nextBounds.right - nextBounds.left)
        )

        composeTestRule.onNodeWithTag("full_player_play_pause_btn").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("full_player_next_btn").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("full_player_prev_btn").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("full_player_shuffle_btn").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("full_player_eq_btn").performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, playPauseCount)
        assertEquals(1, nextCount)
        assertEquals(1, prevCount)
        assertEquals(1, shuffleCount)
        assertEquals(0, rideModeClicks)
        assertEquals(1, eqClicks)
    }

    @Test
    fun `miniPlayerBar displays track details and responds to play pause next and expand clicks`() {
        var playPauseClicks = 0
        var nextClicks = 0
        var barClicks = 0

        composeTestRule.setContent {
            MyApplicationTheme {
                MiniPlayerBar(
                    currentTrack = sampleTrack,
                    isPlaying = false,
                    currentPositionMs = 30_000L,
                    durationMs = 205_000L,
                    orderBadge = 2,
                    isShuffleActive = false,
                    isSleepTimerActive = false,
                    sleepTimerSecondsRemaining = 0L,
                    currentDecibels = -4.0f,
                    onTogglePlayPause = { playPauseClicks++ },
                    onPlayNext = { nextClicks++ },
                    onBarClick = { barClicks++ }
                )
            }
        }

        composeTestRule.onNodeWithText("Midnight Apex").assertIsDisplayed()
        composeTestRule.onNodeWithText("Velocity Crew").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mini_player_play_pause").performClick()
        composeTestRule.onNodeWithTag("mini_player_next").performClick()
        composeTestRule.onNodeWithTag("mini_player_bar").performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, playPauseClicks)
        assertEquals(1, nextClicks)
        assertEquals(1, barClicks)
    }

    @Test
    fun `audioSettingsModal shows Balanced Balanced Plus and Vocal Mode with descriptions connected to engine`() {
        val selectedProfiles = mutableListOf<AudioProfileMode>()
        var appliedPreset: Pair<String, Int>? = null

        composeTestRule.setContent {
            MyApplicationTheme {
                EqualizerModal(
                    currentSettings = UserSettings(),
                    loudnessNormalizationActive = true,
                    targetLoudnessLufs = -16.0f,
                    appliedGainDb = 0.5f,
                    onApplyPreset = { preset, bass -> appliedPreset = preset to bass },
                    onToggleHiRes = {},
                    onToggleLoudnessNormalization = {},
                    onSetTargetLoudness = {},
                    onSelectAudioProfile = { selectedProfiles.add(it) },
                    onDismiss = {}
                )
            }
        }

        composeTestRule.onNodeWithText("PENGATURAN AUDIO").assertIsDisplayed()
        composeTestRule.onNodeWithTag("eq_audio_profile_BALANCED").assertIsDisplayed()
        composeTestRule.onNodeWithTag("eq_audio_profile_BALANCED_PLUS").assertIsDisplayed()
        composeTestRule.onNodeWithTag("eq_audio_profile_VOCAL").assertIsDisplayed()
        composeTestRule.onNodeWithText("Vocal Mode").assertIsDisplayed()
        composeTestRule.onNodeWithText(
            "Karakter suara natural dan jernih tanpa penguatan berlebih."
        ).assertIsDisplayed()

        composeTestRule.onNodeWithTag("eq_audio_profile_BALANCED").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("eq_audio_profile_VOCAL").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("eq_audio_profile_BALANCED_PLUS").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("apply_eq_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals(
            listOf(AudioProfileMode.BALANCED, AudioProfileMode.VOCAL, AudioProfileMode.BALANCED_PLUS),
            selectedProfiles
        )
        assertEquals("Balanced Plus", appliedPreset?.first)
    }

    @Test
    fun `sleepTimerModal supports immediate stop finish current song and fade out`() {
        var startedTimer: Triple<Int, Boolean, Boolean>? = null

        composeTestRule.setContent {
            MyApplicationTheme {
                SleepTimerModal(
                    currentSettings = UserSettings(
                        sleepTimerMinutes = 30,
                        sleepModeFinishSong = false,
                        sleepVolumeFade = true
                    ),
                    isTimerActive = false,
                    remainingSeconds = 0L,
                    currentDecibels = -6.0f,
                    onStartTimer = { mins, finishSong, fade, _ ->
                        startedTimer = Triple(mins, finishSong, fade)
                    },
                    onCancelTimer = {},
                    onUpdateHearingProtection = { _, _, _ -> },
                    onDismiss = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Tunggu Lagu Selesai Dahulu").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Langsung Berhenti Seketika").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Peredupan Halus (Fade-Out)").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("sleep_option_finish_song").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("apply_sleep_timer_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals(Triple(30, true, true), startedTimer)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp")
    fun `library header trackCard and rideMode remain responsive and unclipped on compact 320dp phone`() {
        var playlistAdded = false
        var rideOpened = false

        composeTestRule.setContent {
            MyApplicationTheme {
                Column {
                    MinimalistHeader(
                        selectedCategory = "Semua",
                        onCategorySelected = {},
                        searchQuery = "",
                        onSearchQueryChanged = {},
                        isShuffleActive = true,
                        onToggleShuffle = {},
                        onReshuffle = {},
                        currentQueuePos = 1,
                        totalQueueCount = 4,
                        sortByShuffle = false,
                        onToggleSortByShuffle = {},
                        isSleepTimerActive = false,
                        sleepTimerSecondsRemaining = 0L,
                        loudnessNormalizationActive = true,
                        onSelectPlaylist = {},
                        onOpenPlaylistModal = {},
                        onCreatePlaylistClick = {},
                        onOpenSleepTimer = {},
                        onOpenEqualizer = {},
                        onImportMusic = {},
                        onOpenSettings = {},
                        onEnterRideMode = { rideOpened = true }
                    )
                    TrackCard(
                        track = sampleTrack,
                        orderNumber = 1,
                        isShuffleActive = true,
                        isCurrentlyPlaying = true,
                        onTrackClick = {},
                        isFavorite = true,
                        onFavoriteToggle = {},
                        onAddToPlaylistClick = { playlistAdded = true },
                        onDeleteClick = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("PLAYLISH").assertIsDisplayed()
        composeTestRule.onNodeWithTag("playlist_top_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("import_music_top_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("reshuffle_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Midnight Apex").assertIsDisplayed()
        composeTestRule.onNodeWithText("3:25").assertIsDisplayed()

        // Overflow menu opens cleanly even on narrow 320dp phone
        composeTestRule.onNodeWithTag("track_more_p2_track_1").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("add_to_playlist_p2_track_1").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        assertFalse(rideOpened)
        assertTrue(playlistAdded)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp")
    fun `rideModeScreen controls and safety reminder fit cleanly on compact 320dp small screen`() {
        var playClicks = 0

        composeTestRule.setContent {
            MyApplicationTheme {
                RideModeScreen(
                    track = sampleTrack,
                    isPlaying = false,
                    currentPositionMs = 20_000L,
                    durationMs = 205_000L,
                    queuePosition = 1,
                    totalQueueCount = 4,
                    userVolumePercent = 70,
                    effectiveVolumePercent = 70,
                    hearingProtectionEnabled = true,
                    maxSafeVolumePercent = 75,
                    currentDecibels = -3.2f,
                    isSleepTimerActive = false,
                    sleepTimerSecondsRemaining = 0L,
                    isWaitingForTrackEndToSleep = false,
                    audioProfileMode = AudioProfileMode.BALANCED_PLUS,
                    loudnessNormalizationEnabled = true,
                    appliedGainDb = 0.0f,
                    onTogglePlayPause = { playClicks++ },
                    onPlayNext = {},
                    onPlayPrevious = {},
                    onSeekTo = {},
                    onVolumeChange = {},
                    onOpenSleepTimer = {},
                    onSelectAudioProfile = {},
                    onExitRideMode = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("ride_mode_safety_warning").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ride_play_pause_btn").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("ride_prev_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ride_next_btn").assertIsDisplayed()
        composeTestRule.waitForIdle()

        assertEquals(1, playClicks)
    }

    @Test
    fun `viewModel navigation fullPlayer rideMode shuffle and audio profile integration works`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = androidx.lifecycle.ViewModelStore()
        val vm = androidx.lifecycle.ViewModelProvider(
            store,
            androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory(app)
        )[MusicPlayerViewModel::class.java]
        try {
            // Full player navigation
            assertFalse(vm.uiState.value.isFullPlayerOpen)
            vm.openFullPlayer()
            assertTrue(vm.uiState.value.isFullPlayerOpen)
            vm.closeFullPlayer()
            assertFalse(vm.uiState.value.isFullPlayerOpen)

            // Single main player enforcement: Ride Mode overlay stays disabled
            vm.enterRideMode()
            assertFalse(vm.uiState.value.isRideModeActive)
            vm.exitRideMode()
            assertFalse(vm.uiState.value.isRideModeActive)

            // Audio profile presets stay connected to ViewModel + DataStore state
            fun waitUntilProfile(expected: AudioProfileMode) {
                val deadline = System.currentTimeMillis() + 3_000L
                while (vm.uiState.value.audioProfileMode != expected && System.currentTimeMillis() < deadline) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    Thread.sleep(25L)
                }
                assertEquals(expected, vm.uiState.value.audioProfileMode)
            }

            vm.setAudioProfileMode(AudioProfileMode.BALANCED)
            waitUntilProfile(AudioProfileMode.BALANCED)
            vm.setAudioProfileMode(AudioProfileMode.VOCAL)
            waitUntilProfile(AudioProfileMode.VOCAL)
            vm.setAudioProfileMode(AudioProfileMode.BALANCED_PLUS)
            waitUntilProfile(AudioProfileMode.BALANCED_PLUS)

            // Shuffle toggle preserves consistency
            val beforeShuffle = vm.uiState.value.isShuffleEnabled
            vm.toggleShuffle()
            assertEquals(!beforeShuffle, vm.uiState.value.isShuffleEnabled)
            vm.toggleShuffle()
            assertEquals(beforeShuffle, vm.uiState.value.isShuffleEnabled)
        } finally {
            store.clear()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
    }
}
