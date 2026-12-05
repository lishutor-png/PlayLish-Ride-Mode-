package com.example

import android.app.Application
import android.content.Intent
import android.media.AudioManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioPlayerEngine
import com.example.audio.BalancedPlusDspPipeline
import com.example.audio.LoudnessAnalyzer
import com.example.audio.MediaPlaybackService
import com.example.audio.MusicPlaybackCoordinator
import com.example.data.model.AudioProfileMode
import com.example.data.model.Track
import com.example.ui.screens.RideModeScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.MusicPlayerViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BalancedPlusAndRideModeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val sampleRate = 44100

    private fun generateStereoSineMix(
        durationSeconds: Float,
        generator: (t: Double, sampleIdx: Int) -> Double
    ): FloatArray {
        val frames = (sampleRate * durationSeconds).toInt()
        val pcm = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val t = i.toDouble() / sampleRate.toDouble()
            val sample = generator(t, i).toFloat()
            pcm[i * 2] = sample
            pcm[i * 2 + 1] = sample
        }
        return pcm
    }

    private fun processWithBalancedPlus(
        interleavedStereo: FloatArray,
        integratedLufs: Float,
        truePeakDbtp: Float,
        profileMode: AudioProfileMode,
        vocalClarityEnabled: Boolean = true,
        dynamicControlEnabled: Boolean = true,
        truePeakLimiterEnabled: Boolean = true,
        customPresetName: String? = null,
        bassBoostLevel: Int = 200
    ): Pair<FloatArray, BalancedPlusDspPipeline.GainStagingResult> {
        val config = BalancedPlusDspPipeline.buildSafeConfig(
            profileMode = profileMode,
            vocalClarityEnabled = vocalClarityEnabled,
            dynamicControlEnabled = dynamicControlEnabled,
            truePeakLimiterEnabled = truePeakLimiterEnabled,
            customPresetName = customPresetName,
            bassBoostLevel = bassBoostLevel
        )
        val staging = BalancedPlusDspPipeline.computeSafeGainStaging(
            normalizationEnabled = true,
            targetLufs = LoudnessAnalyzer.REFERENCE_LUFS,
            integratedLufs = integratedLufs,
            legacyReplayGainDb = 0.0f,
            truePeakDbtp = truePeakDbtp,
            dspConfig = config
        )
        val processor = BalancedPlusDspPipeline.Processor(sampleRate)
        processor.configure(config, staging.linearMultiplier)
        processor.resetGainImmediate(staging.linearMultiplier)
        val output = interleavedStereo.copyOf()
        processor.processStereoInterleaved(output, output.size / 2)
        return output to staging
    }

    private fun measureMaxAbs(pcm: FloatArray): Float {
        var maxV = 0f
        for (s in pcm) {
            assertFalse("Sample must never be NaN", s.isNaN())
            assertFalse("Sample must never be Infinite", s.isInfinite())
            val a = abs(s)
            if (a > maxV) maxV = a
        }
        return maxV
    }

    private fun measureRmsDb(pcm: FloatArray): Float {
        var sumSq = 0.0
        for (s in pcm) {
            sumSq += s.toDouble() * s.toDouble()
        }
        val rms = sqrt(sumSq / pcm.size.coerceAtLeast(1))
        return if (rms <= 1e-9) -90f else (20.0 * log10(rms)).toFloat()
    }

    // -------------------------------------------------------------------------
    // 1. SIX MANDATORY MUSIC PROFILES: NORMALIZATION & CLIPPING VERIFICATION
    // -------------------------------------------------------------------------

    @Test
    fun `profile 1 quiet vocal is measured accurately and safely boosted without distortion`() {
        val quietVocal = generateStereoSineMix(2.5f) { t, _ ->
            // Mid-range vocal fundamental + formants at quiet level (~-27 LUFS)
            val env = 0.65 + 0.35 * sin(2.0 * PI * 2.2 * t)
            env * (0.045 * sin(2.0 * PI * 320.0 * t) +
                0.035 * sin(2.0 * PI * 1150.0 * t) +
                0.025 * sin(2.0 * PI * 2600.0 * t))
        }
        val analysis = LoudnessAnalyzer.analyzePcm(quietVocal, sampleRate, 2)
        assertTrue("Quiet vocal should measure below -22 LUFS (got ${analysis.integratedLufs})", analysis.integratedLufs < -22.0f)

        val (processed, staging) = processWithBalancedPlus(
            interleavedStereo = quietVocal,
            integratedLufs = analysis.integratedLufs,
            truePeakDbtp = analysis.truePeakDbtp,
            profileMode = AudioProfileMode.VOCAL
        )
        // Must boost safely (capped <= +6.0 dB so no excessive gain amplification)
        assertTrue("Quiet track should receive positive boost (got ${staging.appliedGainDb})", staging.appliedGainDb > 2.0f)
        assertTrue("Boost must not exceed +6 dB cap", staging.appliedGainDb <= BalancedPlusDspPipeline.MAX_SAFE_NORM_GAIN_DB + 0.01f)

        val maxPeak = measureMaxAbs(processed)
        assertTrue("Processed quiet vocal must remain well below ceiling ($maxPeak)", maxPeak <= BalancedPlusDspPipeline.TRUE_PEAK_CEILING_LINEAR + 0.01f)
    }

    @Test
    fun `profile 2 loud vocal is attenuated toward -16 LUFS with zero clipping`() {
        val loudVocal = generateStereoSineMix(2.5f) { t, _ ->
            // Hot mastered vocal track near 0 dBFS peak (~-6 LUFS)
            0.55 * sin(2.0 * PI * 440.0 * t) +
                0.30 * sin(2.0 * PI * 1800.0 * t) +
                0.12 * sin(2.0 * PI * 3200.0 * t)
        }
        val analysis = LoudnessAnalyzer.analyzePcm(loudVocal, sampleRate, 2)
        assertTrue("Loud vocal should exceed -12 LUFS (got ${analysis.integratedLufs})", analysis.integratedLufs > -12.0f)

        val (processed, staging) = processWithBalancedPlus(
            interleavedStereo = loudVocal,
            integratedLufs = analysis.integratedLufs,
            truePeakDbtp = analysis.truePeakDbtp,
            profileMode = AudioProfileMode.BALANCED_PLUS
        )
        assertTrue("Loud track must be attenuated (got ${staging.appliedGainDb} dB)", staging.appliedGainDb < -3.0f)

        val maxPeak = measureMaxAbs(processed)
        assertTrue("True peak limiter ceiling (-1 dBTP ~ 0.891) violated: $maxPeak", maxPeak <= 0.905f)
        assertFalse("Zero clipping allowed above 1.0", processed.any { abs(it) > 1.0f })
    }

    @Test
    fun `profile 3 bass-heavy music never clips across Balanced, Vocal, and Balanced Plus modes`() {
        val bassHeavy = generateStereoSineMix(2.5f) { t, _ ->
            val kickEnv = exp(-((t % 0.5) * 14.0))
            val subBass = 0.65 * sin(2.0 * PI * 55.0 * t)
            val punch = 0.30 * kickEnv * sin(2.0 * PI * 110.0 * t)
            (subBass + punch).coerceIn(-0.98, 0.98)
        }
        val analysis = LoudnessAnalyzer.analyzePcm(bassHeavy, sampleRate, 2)

        AudioProfileMode.entries.forEach { mode ->
            val (processed, _) = processWithBalancedPlus(
                interleavedStereo = bassHeavy,
                integratedLufs = analysis.integratedLufs,
                truePeakDbtp = analysis.truePeakDbtp,
                profileMode = mode,
                customPresetName = if (mode == AudioProfileMode.BALANCED_PLUS) "Bass Boost" else null,
                bassBoostLevel = 600
            )
            val peak = measureMaxAbs(processed)
            assertTrue("Mode $mode must keep bass-heavy output <= -1 dBTP ceiling (peak=$peak)", peak <= 0.91f)
            assertFalse("Mode $mode clipped!", processed.any { abs(it) > 1.0f })
        }
    }

    @Test
    fun `profile 4 acoustic music retains natural dynamics and crest factor under Dynamic Control`() {
        val acoustic = generateStereoSineMix(3.0f) { t, _ ->
            // Plucked acoustic transient every 0.75s with natural decay
            val localT = t % 0.75
            val pluckEnv = exp(-localT * 6.5)
            pluckEnv * (0.48 * sin(2.0 * PI * 246.94 * t) +
                0.28 * sin(2.0 * PI * 493.88 * t) +
                0.15 * sin(2.0 * PI * 740.0 * t))
        }
        val analysis = LoudnessAnalyzer.analyzePcm(acoustic, sampleRate, 2)

        val (processedDynamicOn, _) = processWithBalancedPlus(
            interleavedStereo = acoustic,
            integratedLufs = analysis.integratedLufs,
            truePeakDbtp = analysis.truePeakDbtp,
            profileMode = AudioProfileMode.BALANCED_PLUS,
            dynamicControlEnabled = true
        )
        val outMax = measureMaxAbs(processedDynamicOn)
        val outRmsDb = measureRmsDb(processedDynamicOn)
        val outPeakDb = 20.0f * log10(max(outMax, 1e-6f))
        val outCrestDb = outPeakDb - outRmsDb

        assertTrue("Output peak must remain safely bounded ($outMax)", outMax <= 0.91f)
        assertTrue("Acoustic music must retain dynamic crest factor >= 6 dB (got $outCrestDb dB)", outCrestDb >= 6.0f)
    }

    @Test
    fun `profile 5 high dynamic range handles quiet intro and full crescendo without clipping`() {
        val highDynamic = generateStereoSineMix(3.2f) { t, _ ->
            if (t < 1.6) {
                // Soft quiet intro (~-34 dBFS)
                0.025 * sin(2.0 * PI * 440.0 * t) + 0.015 * sin(2.0 * PI * 660.0 * t)
            } else {
                // Full-scale orchestral crescendo near 0 dBFS
                0.55 * sin(2.0 * PI * 220.0 * t) +
                    0.35 * sin(2.0 * PI * 880.0 * t) +
                    0.12 * sin(2.0 * PI * 1760.0 * t)
            }
        }
        val analysis = LoudnessAnalyzer.analyzePcm(highDynamic, sampleRate, 2)
        val (processed, staging) = processWithBalancedPlus(
            interleavedStereo = highDynamic,
            integratedLufs = analysis.integratedLufs,
            truePeakDbtp = analysis.truePeakDbtp,
            profileMode = AudioProfileMode.BALANCED_PLUS
        )

        // Crescendo peaks must still be protected below -1 dBTP!
        assertTrue("Peak protection should activate for crescendo when boosting would exceed ceiling or clip",
            measureMaxAbs(processed) <= 0.91f)
        assertTrue("Predicted true peak must respect -1 dBTP ceiling (got ${staging.predictedTruePeakDbtp})",
            staging.predictedTruePeakDbtp <= BalancedPlusDspPipeline.TRUE_PEAK_CEILING_DBTP + 0.05f || staging.peakProtected)
    }

    @Test
    fun `profile 6 low quality noisy recording avoids harsh treble boost and never clips`() {
        val rng = Random(42)
        val lowQuality = generateStereoSineMix(2.0f) { t, _ ->
            val narrowVoice = 0.22 * sin(2.0 * PI * 750.0 * t) + 0.14 * sin(2.0 * PI * 1500.0 * t)
            val hiss = (rng.nextDouble() * 2.0 - 1.0) * 0.06
            val slightDc = 0.03
            (narrowVoice + hiss + slightDc).coerceIn(-0.99, 0.99)
        }
        val analysis = LoudnessAnalyzer.analyzePcm(lowQuality, sampleRate, 2)

        val vocalConfig = BalancedPlusDspPipeline.buildSafeConfig(
            profileMode = AudioProfileMode.VOCAL,
            vocalClarityEnabled = true,
            dynamicControlEnabled = true,
            truePeakLimiterEnabled = true
        )
        // Vocal Mode must NOT boost 14 kHz treble excessively
        assertTrue("Vocal Mode must not amplify high-frequency hiss at 14 kHz", vocalConfig.eqBandsDb[4] <= 0.0f)

        val (processed, _) = processWithBalancedPlus(
            interleavedStereo = lowQuality,
            integratedLufs = analysis.integratedLufs,
            truePeakDbtp = analysis.truePeakDbtp,
            profileMode = AudioProfileMode.VOCAL
        )
        assertTrue("Low quality recording must not clip", measureMaxAbs(processed) <= 0.91f)
    }

    // -------------------------------------------------------------------------
    // 2. PRESETS, TRANSITIONS, FADE, TIMER, PAUSE/RESUME, WIRED HEADSET
    // -------------------------------------------------------------------------

    @Test
    fun `all presets enforce safe gain limits and zero clipping on hot 0 dBFS signal`() {
        val hotBurst = generateStereoSineMix(1.5f) { t, _ ->
            0.49 * sin(2.0 * PI * 80.0 * t) + 0.49 * sin(2.0 * PI * 2500.0 * t)
        }
        val presets = listOf("Balanced Plus", "Vocal Focus", "Sport Dynamic", "Bass Boost", "Treble", "Sleep Soft", "Flat")

        presets.forEach { preset ->
            val cfg = BalancedPlusDspPipeline.buildSafeConfig(
                profileMode = AudioProfileMode.BALANCED_PLUS,
                vocalClarityEnabled = true,
                dynamicControlEnabled = true,
                truePeakLimiterEnabled = true,
                customPresetName = preset,
                bassBoostLevel = 1000 // Deliberate extreme input to verify clamping
            )
            assertTrue("Bass boost must be clamped <= 600", cfg.bassBoostLevel <= 600)
            cfg.eqBandsDb.forEach { bandDb ->
                assertTrue("EQ band $bandDb out of safe bounds",
                    bandDb in BalancedPlusDspPipeline.MIN_SAFE_EQ_BAND_DB..BalancedPlusDspPipeline.MAX_SAFE_EQ_BAND_DB)
            }

            val (processed, _) = processWithBalancedPlus(
                interleavedStereo = hotBurst,
                integratedLufs = -5.0f,
                truePeakDbtp = -0.1f,
                profileMode = AudioProfileMode.BALANCED_PLUS,
                customPresetName = preset,
                bassBoostLevel = 1000
            )
            assertTrue("Preset $preset caused clipping!", measureMaxAbs(processed) <= 0.91f)
        }
    }

    @Test
    fun `track switching, pause, resume, and fade multiplier preserve normalization and avoid volume spikes`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val engine = AudioPlayerEngine(context = app, onTrackCompleted = {})

        val quietTrack = Track(
            id = "quiet_1", title = "Quiet Track", artist = "Vocalist", album = "Acoustic",
            durationMs = 120_000L, integratedLufs = -24.0f, truePeakDbtp = -8.0f, loudnessAnalyzed = true
        )
        val loudTrack = Track(
            id = "loud_2", title = "Loud Track", artist = "Rock", album = "Live",
            durationMs = 120_000L, integratedLufs = -8.0f, truePeakDbtp = -0.2f, loudnessAnalyzed = true
        )

        engine.setExtraAudioProcessingEnabled(true)
        engine.setLoudnessNormalization(true, -16.0f)
        engine.setHearingSafety(true, 100)
        engine.setUserVolume(0.85f)

        // 1. Switch to quiet track: positive safe boost applied
        engine.playTrack(quietTrack)
        assertTrue(engine.appliedNormalizationGainDb > 0f)
        assertTrue(engine.effectiveVolume in 0.0f..1.0f)

        // 2. Switch immediately to loud track: negative attenuation applied, no overshoot > 1.0
        engine.playTrack(loudTrack)
        assertTrue("Loud track must be attenuated (got ${engine.appliedNormalizationGainDb})",
            engine.appliedNormalizationGainDb < -4.0f)
        assertTrue("Effective volume never exceeds 1.0f on transition", engine.effectiveVolume <= 1.0f)

        // 3. Sleep timer fade out composes cleanly without altering normalization gain
        val normBeforeFade = engine.normalizationMultiplier
        engine.setFadeMultiplier(0.4f)
        assertEquals(normBeforeFade, engine.normalizationMultiplier, 0.001f)
        assertTrue(engine.effectiveVolume < 0.5f)
        engine.setFadeMultiplier(1.0f)

        // 4. Pause & Resume preserve position and playback state
        engine.seekTo(25_000L)
        engine.pause()
        assertFalse(engine.isPlaying)
        assertEquals(25_000L, engine.currentPosition)
        engine.resume()
        assertTrue(engine.isPlaying)
        assertEquals(25_000L, engine.currentPosition)

        engine.stop()
    }

    @Test
    fun `wired headset disconnection triggers pause via ACTION_AUDIO_BECOMING_NOISY`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val controller = Robolectric.buildService(MediaPlaybackService::class.java).create()
        val service = controller.get()

        var pauseActionCalled = false
        MusicPlaybackCoordinator.onPauseAction = { pauseActionCalled = true }

        val playingTrack = Track(
            id = "headset_track",
            title = "Headset Check",
            artist = "Tester",
            album = "Ride",
            durationMs = 120_000L
        )
        MusicPlaybackCoordinator.updatePlaybackState(
            context = app,
            track = playingTrack,
            isPlaying = true,
            positionMs = 1000L,
            durationMs = 120_000L
        )
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        app.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        assertTrue("Unplugging wired headset must trigger pause callback", pauseActionCalled)
        MusicPlaybackCoordinator.updatePlaybackState(
            context = app,
            track = null,
            isPlaying = false,
            positionMs = 0L,
            durationMs = 0L
        )
        MusicPlaybackCoordinator.onPauseAction = null
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        controller.destroy()
        assertTrue(service != null)
    }

    @Test
    fun `viewModel manages Ride Mode, Sleep Timer modes, and manual volume without noise auto-boost`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = androidx.lifecycle.ViewModelStore()
        val vm = androidx.lifecycle.ViewModelProvider(
            store,
            androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory(app)
        )[MusicPlayerViewModel::class.java]
        try {
            // Single main music player enforcement: enterRideMode does not open a separate player screen
            assertFalse(vm.uiState.value.isRideModeActive)
            vm.enterRideMode()
            assertFalse(vm.uiState.value.isRideModeActive)
            vm.exitRideMode()
            assertFalse(vm.uiState.value.isRideModeActive)

            // Manual volume changes reflect directly without auto-adjusting
            vm.setUserVolume(60)
            assertEquals(60, vm.uiState.value.userVolumePercent)
            vm.adjustUserVolume(10)
            assertEquals(70, vm.uiState.value.userVolumePercent)

            // Sleep Timer: immediate mode vs finish current song mode
            vm.startSleepTimer(minutes = 15, finishCurrentSong = false, fadeVolume = true, fadeDurationSec = 10)
            assertTrue(vm.uiState.value.isSleepTimerActive)
            assertFalse(vm.uiState.value.isWaitingForTrackEndToSleep)
            vm.cancelSleepTimer()
            assertFalse(vm.uiState.value.isSleepTimerActive)

            vm.startSleepTimer(minutes = 10, finishCurrentSong = true, fadeVolume = true, fadeDurationSec = 15)
            assertTrue(vm.uiState.value.isSleepTimerActive)
            vm.cancelSleepTimer()
            assertFalse(vm.uiState.value.isSleepTimerActive)
        } finally {
            store.clear()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
    }

    @Test
    fun `rideModeScreen renders safety warning, large controls, volume, sleep timer, and profile switches`() {
        val sampleTrack = Track(
            id = "demo_1",
            title = "Highway Horizon",
            artist = "Apex Riders",
            album = "Night Ride",
            durationMs = 210_000L,
            integratedLufs = -18.2f,
            truePeakDbtp = -1.1f,
            loudnessAnalyzed = true
        )
        var playPauseClicks = 0
        var nextClicks = 0
        var sleepClicks = 0
        var exited = false
        var selectedMode = AudioProfileMode.BALANCED_PLUS

        var prevClicks = 0
        var lastVol = 75

        composeTestRule.setContent {
            MyApplicationTheme {
                RideModeScreen(
                    track = sampleTrack,
                    isPlaying = true,
                    currentPositionMs = 45_000L,
                    durationMs = 210_000L,
                    queuePosition = 1,
                    totalQueueCount = 5,
                    userVolumePercent = 75,
                    effectiveVolumePercent = 75,
                    hearingProtectionEnabled = true,
                    maxSafeVolumePercent = 80,
                    currentDecibels = -2.5f,
                    isSleepTimerActive = false,
                    sleepTimerSecondsRemaining = 0L,
                    isWaitingForTrackEndToSleep = false,
                    audioProfileMode = selectedMode,
                    loudnessNormalizationEnabled = true,
                    appliedGainDb = 2.2f,
                    onTogglePlayPause = { playPauseClicks++ },
                    onPlayNext = { nextClicks++ },
                    onPlayPrevious = { prevClicks++ },
                    onSeekTo = {},
                    onVolumeChange = { lastVol = it },
                    onOpenSleepTimer = { sleepClicks++ },
                    onSelectAudioProfile = { selectedMode = it },
                    onExitRideMode = { exited = true }
                )
            }
        }

        composeTestRule.onNodeWithTag("ride_mode_safety_warning").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ride_playback_status_badge").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ride_track_title").assertIsDisplayed()
        composeTestRule.onNodeWithText("Highway Horizon").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ride_sleep_timer_btn").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("ride_prev_btn").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("ride_play_pause_btn").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("ride_next_btn").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("ride_vol_up_btn").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("ride_mode_profile_VOCAL").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("exit_ride_mode_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, playPauseClicks)
        assertEquals(1, prevClicks)
        assertEquals(1, nextClicks)
        assertEquals(1, sleepClicks)
        assertEquals(80, lastVol)
        assertEquals(AudioProfileMode.VOCAL, selectedMode)
        assertTrue(exited)
    }
}
