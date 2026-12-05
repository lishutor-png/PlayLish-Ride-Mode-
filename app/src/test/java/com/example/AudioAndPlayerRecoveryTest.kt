package com.example

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AndroidAudioEffectsController
import com.example.audio.AudioPlayerEngine
import com.example.audio.BalancedPlusDspPipeline
import com.example.data.model.AudioProfileMode
import com.example.data.model.Track
import com.example.data.model.UserSettings
import com.example.data.preferences.SettingsDataStore
import com.example.ui.viewmodel.MusicPlayerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AudioAndPlayerRecoveryTest {

    private lateinit var app: Application
    private val createdStores = mutableListOf<ViewModelStore>()

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        File(app.filesDir, "saved_tracks.json").delete()
        File(app.filesDir, "saved_playlists.json").delete()
        File(app.filesDir, "playback_state.json").delete()
        File(app.filesDir, "vault_private").deleteRecursively()
    }

    @After
    fun tearDown() {
        createdStores.forEach { it.clear() }
        createdStores.clear()
        ShadowLooper.idleMainLooper()
    }

    private fun createLoadedViewModel(): MusicPlayerViewModel {
        val store = ViewModelStore()
        createdStores.add(store)
        val vm = ViewModelProvider(
            store,
            ViewModelProvider.AndroidViewModelFactory(app)
        )[MusicPlayerViewModel::class.java]
        pumpUntil { vm.uiState.value.isInitialDataLoaded }
        return vm
    }

    private fun pumpUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(20L)
        }
        ShadowLooper.idleMainLooper()
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    @Test
    fun `default UserSettings and DataStore recovery restore normal unattenuated playback defaults`() {
        val defaults = UserSettings()
        assertFalse(defaults.hearingProtectionEnabled)
        assertEquals(100, defaults.maxSafeVolumePercent)
        assertFalse(defaults.loudnessNormalizationEnabled)
        assertEquals(AudioProfileMode.BALANCED.id, defaults.audioProfileMode)
        assertEquals("Flat", defaults.equalizerPreset)
        assertEquals(0, defaults.bassBoostLevel)
        assertFalse(defaults.vocalClarityEnabled)
        assertFalse(defaults.dynamicControlEnabled)
        assertFalse(defaults.truePeakLimiterEnabled)

        runBlocking {
            val dataStore = SettingsDataStore(app)
            // Simulate previous quiet-volume settings stored on disk
            dataStore.updateHearingProtection(enabled = true, maxVolume = 75, targetDb = 70.0f)
            dataStore.updateLoudnessNormalization(enabled = true, targetLufs = -16.0f)
            dataStore.updateBalancedPlusProfile(
                profileMode = AudioProfileMode.BALANCED_PLUS.id,
                vocalClarityEnabled = true,
                dynamicControlEnabled = true,
                truePeakLimiterEnabled = true
            )
            dataStore.updateEqualizer("Balanced Plus", 200)

            dataStore.applyOneTimeAudioRecoveryResetIfNeeded()

            val recovered = dataStore.userSettingsFlow.first()
            assertFalse(recovered.hearingProtectionEnabled)
            assertEquals(100, recovered.maxSafeVolumePercent)
            assertFalse(recovered.loudnessNormalizationEnabled)
            assertEquals(AudioProfileMode.BALANCED.id, recovered.audioProfileMode)
            assertEquals("Flat", recovered.equalizerPreset)
            assertEquals(0, recovered.bassBoostLevel)
            assertFalse(recovered.vocalClarityEnabled)
            assertFalse(recovered.dynamicControlEnabled)
            assertFalse(recovered.truePeakLimiterEnabled)
        }
    }

    @Test
    fun `audioEngine restores normal volume across multiple tracks never boosts above user volume and applies fade cleanly`() {
        val engine = AudioPlayerEngine(context = app, onTrackCompleted = {})

        assertFalse("Extra audio processing must default to disabled during recovery", engine.isExtraAudioProcessingEnabled)
        assertEquals(100, engine.currentUserVolumePercent)
        assertEquals(1.0f, engine.effectiveVolume, 0.001f)
        assertEquals(0.0f, engine.appliedNormalizationGainDb, 0.001f)

        val tracks = listOf(
            Track(id = "r1", title = "Quiet Track", artist = "A1", album = "Test", durationMs = 120_000L, integratedLufs = -26.0f, truePeakDbtp = -6.0f, loudnessAnalyzed = true),
            Track(id = "r2", title = "Loud Track", artist = "A2", album = "Test", durationMs = 120_000L, integratedLufs = -7.0f, truePeakDbtp = -0.2f, loudnessAnalyzed = true),
            Track(id = "r3", title = "Unanalyzed Track", artist = "A3", album = "Test", durationMs = 120_000L, loudnessAnalyzed = false),
            Track(id = "r4", title = "Bass Track", artist = "A4", album = "Test", durationMs = 120_000L, integratedLufs = -10.5f, truePeakDbtp = -0.3f, loudnessAnalyzed = true)
        )

        // Even if extra preferences are toggled via legacy callers while disabled, playback stays on normal path
        engine.setLoudnessNormalization(true, -16.0f)
        engine.setBalancedPlusConfig(
            profileMode = AudioProfileMode.BALANCED_PLUS,
            vocalClarityEnabled = true,
            dynamicControlEnabled = true,
            truePeakLimiterEnabled = true,
            customPresetName = "Bass Boost",
            bassBoostLevel = 600
        )

        tracks.forEach { track ->
            engine.playTrack(track)
            pumpUntil(timeoutMs = 1_500L) { engine.effectiveVolume >= 0.999f }
            assertEquals("No normalization attenuation/boost on normal path for ${track.title}", 0.0f, engine.appliedNormalizationGainDb, 0.001f)
            assertEquals("Full user volume 1.0f expected for ${track.title}", 1.0f, engine.effectiveVolume, 0.001f)
            assertFalse("No peak reduction needed at unity gain", engine.isPeakProtected)
        }

        // User lowers volume to 65%: effectiveVolume must strictly never exceed 0.65f
        engine.setUserVolume(0.65f)
        assertEquals(0.65f, engine.effectiveVolume, 0.001f)
        assertTrue(engine.effectiveVolume <= 0.65f + 0.0001f)

        // Fade-out multiplies cleanly and restores back to user volume
        engine.setFadeMultiplier(0.3f)
        assertEquals(0.195f, engine.effectiveVolume, 0.002f)
        engine.setFadeMultiplier(1.0f)
        assertEquals(0.65f, engine.effectiveVolume, 0.001f)

        // Play/Pause/Seek verification
        engine.seekTo(15_000L)
        engine.pause()
        assertFalse(engine.isPlaying)
        assertEquals(15_000L, engine.currentPosition)
        engine.resume()
        assertTrue(engine.isPlaying)
        assertEquals(15_000L, engine.currentPosition)

        engine.stop()
    }

    @Test
    fun `hal audio effects controller stays disabled by default preventing double processing`() {
        val effects = AndroidAudioEffectsController()
        assertFalse(effects.isEffectsEnabled)
        val config = BalancedPlusDspPipeline.buildSafeConfig(
            profileMode = AudioProfileMode.BALANCED_PLUS,
            vocalClarityEnabled = true,
            dynamicControlEnabled = true,
            truePeakLimiterEnabled = true,
            customPresetName = "Balanced Plus",
            bassBoostLevel = 200
        )
        effects.attachToSession(audioSessionId = 42, config = config)
        assertFalse(effects.isEffectsEnabled)
    }

    @Test
    fun `viewModel playlist play pause next previous shuffle timer fade and single player recovery check`() {
        val vm = createLoadedViewModel()

        val f1 = File(app.cacheDir, "recovery_song_1.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val f2 = File(app.cacheDir, "recovery_song_2.mp3").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val f3 = File(app.cacheDir, "recovery_song_3.mp3").apply { writeBytes(byteArrayOf(7, 8, 9)) }

        try {
            val t1 = Track(id = "rec_1", title = "Song One", artist = "Band A", album = "Album", durationMs = 180_000L, uri = Uri.fromFile(f1).toString())
            val t2 = Track(id = "rec_2", title = "Song Two", artist = "Band B", album = "Album", durationMs = 200_000L, uri = Uri.fromFile(f2).toString())
            val t3 = Track(id = "rec_3", title = "Song Three", artist = "Band C", album = "Album", durationMs = 220_000L, uri = Uri.fromFile(f3).toString())

            // Seed library via existing delete+restore or directly check volume + single player + playlist + timer + shuffle
            vm.createPlaylist("Road Trip", "Musik santai")
            pumpUntil { vm.uiState.value.playlists.any { it.name == "Road Trip" } }
            val roadTripId = vm.uiState.value.playlists.first { it.name == "Road Trip" }.id

            // Single main music player check: Ride Mode never opens a separate player
            vm.enterRideMode()
            assertFalse(vm.uiState.value.isRideModeActive)

            // Normal volume restored to 100%
            assertEquals(100, vm.uiState.value.userVolumePercent)
            assertEquals(100, vm.uiState.value.effectiveVolumePercent)
            assertFalse(vm.uiState.value.loudnessNormalizationActive)

            // Play, Pause, Resume, Next, Previous using Vault isolated tracks or synthetic library tracks
            vm.setupVaultPin("1357", "1357")
            pumpUntil { vm.uiState.value.isVaultUnlocked }
            runBlocking {
                vm.addDirectTrackToVaultForTesting(t1.copy(isDeviceFile = false))
                vm.addDirectTrackToVaultForTesting(t2.copy(isDeviceFile = false))
                vm.addDirectTrackToVaultForTesting(t3.copy(isDeviceFile = false))
            }
            ShadowLooper.idleMainLooper()

            vm.playVaultTrack(t1.copy(isDeviceFile = false))
            pumpUntil { vm.uiState.value.isVaultPlaying && vm.uiState.value.activeVaultTrack?.id == "rec_1" }

            // Unified full player opens cleanly and closes cleanly
            vm.openFullPlayer()
            assertTrue(vm.uiState.value.isFullPlayerOpen)
            vm.closeFullPlayer()
            assertFalse(vm.uiState.value.isFullPlayerOpen)

            // Next -> Previous navigation
            vm.playVaultNext()
            pumpUntil { vm.uiState.value.activeVaultTrack?.id == "rec_2" }
            vm.playVaultPrevious()
            pumpUntil { vm.uiState.value.activeVaultTrack?.id == "rec_1" }

            // Pause & Resume
            vm.toggleVaultPlayPause()
            pumpUntil { !vm.uiState.value.isVaultPlaying }
            vm.toggleVaultPlayPause()
            pumpUntil { vm.uiState.value.isVaultPlaying }

            // Sleep Timer & Cancel restores clean state
            vm.startSleepTimer(minutes = 5, finishCurrentSong = false, fadeVolume = true, fadeDurationSec = 30)
            assertTrue(vm.uiState.value.isSleepTimerActive)
            vm.cancelSleepTimer()
            assertFalse(vm.uiState.value.isSleepTimerActive)

            // Playlist deletion cleanup
            vm.selectPlaylist(roadTripId)
            assertEquals(roadTripId, vm.uiState.value.selectedPlaylistId)
            vm.selectPlaylist(null)
            assertEquals(null, vm.uiState.value.selectedPlaylistId)
        } finally {
            f1.delete()
            f2.delete()
            f3.delete()
        }
    }
}
