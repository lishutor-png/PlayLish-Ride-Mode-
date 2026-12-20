package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import com.example.data.model.AudioProfileMode
import com.example.data.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin

class AudioPlayerEngine(
    private val context: Context,
    private val onTrackCompleted: () -> Unit,
    private val onPlaybackStateSyncNeeded: ((Boolean) -> Unit)? = null,
    private val onMediaError: ((Track, String) -> Unit)? = null
) {
    private var mediaPlayer: MediaPlayer? = null
    private var currentPfd: ParcelFileDescriptor? = null
    private var synthTrack: AudioTrack? = null
    private var synthJob: Job? = null
    private var fadeInJob: Job? = null
    private var endFadeJob: Job? = null
    private var normRampJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default)

    private val audioEffectsController = AndroidAudioEffectsController()
    private val synthDspProcessor = BalancedPlusDspPipeline.Processor(44100)

    private var currentPlayingTrack: Track? = null
    @Volatile
    private var isCurrentlyPlaying = false
    @Volatile
    private var isPrepared = false
    @Volatile
    private var isPreparing = false
    @Volatile
    private var playWhenPrepared = false
    @Volatile
    private var hasError = false
    @Volatile
    private var recoveryAttempted = false
    @Volatile
    private var currentAllowSynthFallback = true
    @Volatile
    private var currentPositionMillis: Long = 0L

    // Volume Factors (restored to normal unattenuated defaults)
    private var userVolume: Float = 1.0f                // 0.0 to 1.0 (default full user volume)
    private var hearingSafetyCap: Float = 1.0f          // Max ceiling if hearing safety is enabled
    private var isHearingSafetyActive: Boolean = false
    @Volatile
    private var sleepFadeMultiplier: Float = 1.0f       // For sleep timer gradual fade-out
    @Volatile
    private var playbackFadeMultiplier: Float = 1.0f    // For smooth anti-pop Fade-In on play/resume
    @Volatile
    private var endOfTrackFadeMultiplier: Float = 1.0f  // Smooth auto fade-out before track ends (1.0 -> 0.20)
    private var isAutoEndFadeSuppressed: Boolean = false // Suppressed when Sleep Timer fade target owns track end
    @Volatile
    private var activeEndFadeWindowMs: Long = END_FADE_MAX_WINDOW_MS
    @Volatile
    private var endFadeEntryMultiplier: Float = 1.0f

    // Temporarily disable newly added extra DSP/AudioFX/normalization during audio recovery
    @Volatile
    var isExtraAudioProcessingEnabled: Boolean = false
        private set

    // Balanced Plus Audio Engine Config (bypassed while isExtraAudioProcessingEnabled == false)
    private var isLoudnessNormalizationActive: Boolean = false
    private var targetLoudnessLufs: Float = LoudnessAnalyzer.REFERENCE_LUFS // -16.0 LUFS
    private var dspConfig: BalancedPlusDspPipeline.DspConfig = BalancedPlusDspPipeline.buildSafeConfig(
        profileMode = AudioProfileMode.BALANCED,
        vocalClarityEnabled = false,
        dynamicControlEnabled = false,
        truePeakLimiterEnabled = false,
        bassBoostLevel = 0
    )

    @Volatile
    private var smoothedNormMultiplier: Float = 1.0f
    @Volatile
    private var targetNormMultiplier: Float = 1.0f

    var appliedNormalizationGainDb: Float = 0.0f
        private set
    var isPeakProtected: Boolean = false
        private set
    var predictedTruePeakDbtp: Float = BalancedPlusDspPipeline.TRUE_PEAK_CEILING_DBTP
        private set

    val currentDspConfig: BalancedPlusDspPipeline.DspConfig
        get() = dspConfig

    val currentUserVolumePercent: Int
        get() = (userVolume * 100f).toInt().coerceIn(0, 100)

    val normalizationMultiplier: Float
        get() {
            if (!isExtraAudioProcessingEnabled || !isLoudnessNormalizationActive) {
                appliedNormalizationGainDb = 0.0f
                isPeakProtected = false
                targetNormMultiplier = 1.0f
                smoothedNormMultiplier = 1.0f
                return 1.0f
            }
            val staging = recalculateGainStaging()
            return staging.linearMultiplier
        }

    fun setExtraAudioProcessingEnabled(enabled: Boolean) {
        isExtraAudioProcessingEnabled = enabled
        audioEffectsController.setEffectsEnabled(enabled)
        if (!enabled) {
            normRampJob?.cancel()
            appliedNormalizationGainDb = 0.0f
            isPeakProtected = false
            smoothedNormMultiplier = 1.0f
            targetNormMultiplier = 1.0f
        } else {
            recalculateGainStaging()
        }
        applyVolume()
    }

    private fun recalculateGainStaging(): BalancedPlusDspPipeline.GainStagingResult {
        if (!isExtraAudioProcessingEnabled || !isLoudnessNormalizationActive) {
            appliedNormalizationGainDb = 0.0f
            isPeakProtected = false
            predictedTruePeakDbtp = currentPlayingTrack?.truePeakDbtp ?: BalancedPlusDspPipeline.TRUE_PEAK_CEILING_DBTP
            targetNormMultiplier = 1.0f
            smoothedNormMultiplier = 1.0f
            return BalancedPlusDspPipeline.GainStagingResult(
                appliedGainDb = 0.0f,
                linearMultiplier = 1.0f,
                peakProtected = false,
                predictedTruePeakDbtp = predictedTruePeakDbtp
            )
        }
        val track = currentPlayingTrack
        val staging = BalancedPlusDspPipeline.computeSafeGainStaging(
            normalizationEnabled = true,
            targetLufs = targetLoudnessLufs,
            integratedLufs = track?.integratedLufs,
            legacyReplayGainDb = track?.replayGainDb ?: 0.0f,
            truePeakDbtp = track?.truePeakDbtp,
            dspConfig = dspConfig
        )
        appliedNormalizationGainDb = staging.appliedGainDb
        isPeakProtected = staging.peakProtected
        predictedTruePeakDbtp = staging.predictedTruePeakDbtp
        targetNormMultiplier = staging.linearMultiplier
        return staging
    }

    val currentTrack: Track? get() = currentPlayingTrack
    val isPlaying: Boolean get() = isCurrentlyPlaying
    val isPreparingOrPlaying: Boolean get() = isCurrentlyPlaying || (isPreparing && playWhenPrepared)

    val currentPosition: Long
        get() {
            mediaPlayer?.let { mp ->
                if (isPrepared && !hasError) {
                    try {
                        val pos = mp.currentPosition.toLong()
                        if (pos >= 0L) {
                            currentPositionMillis = pos
                            return pos
                        }
                    } catch (_: Exception) {}
                }
            }
            return currentPositionMillis
        }

    val duration: Long
        get() {
            mediaPlayer?.let { mp ->
                if (isPrepared && !hasError) {
                    try {
                        val d = mp.duration.toLong()
                        if (d > 0) return d
                    } catch (_: Exception) {}
                }
            }
            return currentPlayingTrack?.durationMs ?: 0L
        }

    val currentEndOfTrackFadeMultiplier: Float
        get() = endOfTrackFadeMultiplier

    val effectiveVolume: Float
        get() {
            val ceiling = userVolume.coerceIn(0.0f, 1.0f)
            val base = if (isHearingSafetyActive) {
                ceiling.coerceAtMost(hearingSafetyCap)
            } else {
                ceiling
            }
            val norm = if (isExtraAudioProcessingEnabled && isLoudnessNormalizationActive) smoothedNormMultiplier else 1.0f
            // Combine sleep timer fade and auto end-of-track fade without double-attenuating
            val combinedFadeOut = minOf(sleepFadeMultiplier, endOfTrackFadeMultiplier)
            // Never exceed user-set volume or 1.0f; compose fade-in/fade-out cleanly
            return (base * norm * playbackFadeMultiplier * combinedFadeOut).coerceIn(0.0f, ceiling)
        }

    val currentDecibels: Float
        get() {
            val vol = effectiveVolume
            if (vol <= 0.001f) return -60.0f
            return (20.0f * log10(vol)).coerceIn(-60.0f, 0.0f)
        }

    fun playTrack(track: Track, startPositionMs: Long = 0L, allowSynthFallback: Boolean = true) {
        stop()
        recoveryAttempted = false
        currentAllowSynthFallback = allowSynthFallback
        currentPlayingTrack = track
        currentPositionMillis = startPositionMs.coerceAtLeast(0L)
        resetEndOfTrackFadeForPosition(
            durationMs = track.durationMs,
            positionMs = currentPositionMillis,
            entryMultiplier = 1.0f
        )

        // Compute new track's safe LUFS staging and start with smooth ramp & fade-in
        val staging = recalculateGainStaging()
        // Ramp smoothly from previous smoothed gain or gently settle at target without spike
        rampNormalizationMultiplier(target = staging.linearMultiplier, durationMs = 140L)
        triggerFadeIn(durationMs = 220L)

        if (track.isDeviceFile && track.uri != null) {
            playDeviceMedia(track, currentPositionMillis, autoPlay = true)
        } else {
            playSynthesizedTrack(track, currentPositionMillis)
        }
    }

    /**
     * Updates loudness metadata if background EBU R128 analysis finishes while this track is playing.
     * Smoothly ramps gain so the listener never hears an abrupt jump.
     */
    fun updateCurrentTrackLoudness(updatedTrack: Track) {
        if (currentPlayingTrack?.id != updatedTrack.id) return
        currentPlayingTrack = updatedTrack
        val staging = recalculateGainStaging()
        rampNormalizationMultiplier(target = staging.linearMultiplier, durationMs = 200L)
    }

    private fun triggerFadeIn(durationMs: Long = 220L) {
        fadeInJob?.cancel()
        playbackFadeMultiplier = 0.08f
        applyVolume()
        fadeInJob = scope.launch {
            val steps = 10
            val stepMs = (durationMs / steps).coerceAtLeast(10L)
            for (s in 1..steps) {
                if (!isActive) return@launch
                playbackFadeMultiplier = (0.08f + 0.92f * (s.toFloat() / steps.toFloat())).coerceIn(0.0f, 1.0f)
                applyVolume()
                delay(stepMs)
            }
            playbackFadeMultiplier = 1.0f
            applyVolume()
        }
    }

    private fun resetEndOfTrackFadeForPosition(
        durationMs: Long,
        positionMs: Long,
        entryMultiplier: Float
    ) {
        if (isAutoEndFadeSuppressed) {
            activeEndFadeWindowMs = END_FADE_MAX_WINDOW_MS
            endFadeEntryMultiplier = 1.0f
            endOfTrackFadeMultiplier = 1.0f
            applyVolume()
            return
        }
        val safeDur = durationMs.coerceAtLeast(0L)
        val safePos = positionMs.coerceAtLeast(0L)
        val remaining = (safeDur - safePos).coerceAtLeast(0L)
        if (safeDur <= 0L || remaining >= END_FADE_MAX_WINDOW_MS) {
            activeEndFadeWindowMs = END_FADE_MAX_WINDOW_MS
            endFadeEntryMultiplier = 1.0f
            endOfTrackFadeMultiplier = 1.0f
        } else {
            activeEndFadeWindowMs = remaining.coerceAtLeast(1L)
            endFadeEntryMultiplier = entryMultiplier.coerceIn(END_FADE_TARGET_MULTIPLIER, 1.0f)
            endOfTrackFadeMultiplier = endFadeEntryMultiplier
        }
        applyVolume()
    }

    private fun startEndOfTrackFadeMonitor() {
        endFadeJob?.cancel()
        if (isAutoEndFadeSuppressed) {
            endOfTrackFadeMultiplier = 1.0f
            applyVolume()
            return
        }
        val trackDur = duration
        if (trackDur > 0L) {
            resetEndOfTrackFadeForPosition(
                durationMs = trackDur,
                positionMs = currentPosition,
                entryMultiplier = endOfTrackFadeMultiplier
            )
        }
        endFadeJob = scope.launch {
            while (isActive && isCurrentlyPlaying) {
                val dur = duration
                val pos = currentPosition
                if (dur > 0L) {
                    val newMul = computeEndOfTrackFadeMultiplier(
                        durationMs = dur,
                        positionMs = pos,
                        activeFadeWindowMs = activeEndFadeWindowMs,
                        entryMultiplier = endFadeEntryMultiplier
                    )
                    if (abs(newMul - endOfTrackFadeMultiplier) >= 0.002f) {
                        endOfTrackFadeMultiplier = newMul
                        applyVolume()
                    }
                }
                delay(END_FADE_TICK_MS)
            }
        }
    }

    fun evaluateEndOfTrackFadeForTesting(positionMs: Long, durationMs: Long): Float {
        val newMul = computeEndOfTrackFadeMultiplier(
            durationMs = durationMs,
            positionMs = positionMs,
            activeFadeWindowMs = activeEndFadeWindowMs,
            entryMultiplier = endFadeEntryMultiplier
        )
        endOfTrackFadeMultiplier = newMul
        applyVolume()
        return newMul
    }

    private fun rampNormalizationMultiplier(target: Float, durationMs: Long = 140L) {
        normRampJob?.cancel()
        val start = smoothedNormMultiplier
        if (abs(target - start) < 0.01f) {
            smoothedNormMultiplier = target
            applyVolume()
            return
        }
        normRampJob = scope.launch {
            val steps = 8
            val stepMs = (durationMs / steps).coerceAtLeast(10L)
            for (s in 1..steps) {
                if (!isActive) return@launch
                val t = s.toFloat() / steps.toFloat()
                smoothedNormMultiplier = start + (target - start) * t
                applyVolume()
                delay(stepMs)
            }
            smoothedNormMultiplier = target
            applyVolume()
        }
    }

    private fun playDeviceMedia(track: Track, startPositionMs: Long, autoPlay: Boolean) {
        val uriStr = track.uri
        if (uriStr.isNullOrBlank()) {
            playSynthesizedTrack(track, startPositionMs)
            return
        }

        isPreparing = true
        isPrepared = false
        hasError = false
        playWhenPrepared = autoPlay

        try {
            val parsedUri = Uri.parse(uriStr)
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                try {
                    setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
                } catch (_: Exception) {}

                var dataSourceSet = false
                if (parsedUri.scheme == "content") {
                    try {
                        currentPfd?.close()
                        currentPfd = context.contentResolver.openFileDescriptor(parsedUri, "r")
                        currentPfd?.fileDescriptor?.let { fd ->
                            setDataSource(fd)
                            dataSourceSet = true
                        }
                    } catch (_: Exception) {}
                }
                if (!dataSourceSet) {
                    setDataSource(context, parsedUri)
                }

                setOnPreparedListener { mp ->
                    isPreparing = false
                    isPrepared = true
                    hasError = false
                    recoveryAttempted = false

                    if (isExtraAudioProcessingEnabled) {
                        try {
                            audioEffectsController.attachToSession(mp.audioSessionId, dspConfig)
                        } catch (_: Throwable) {}
                    } else {
                        audioEffectsController.release()
                    }

                    val targetPos = currentPositionMillis
                    if (targetPos > 0L) {
                        try {
                            mp.seekTo(targetPos.toInt())
                        } catch (_: Exception) {}
                    }
                    applyVolume()
                    if (playWhenPrepared) {
                        try {
                            mp.start()
                            isCurrentlyPlaying = mp.isPlaying || true
                            startEndOfTrackFadeMonitor()
                        } catch (_: Exception) {
                            isCurrentlyPlaying = false
                            playWhenPrepared = false
                            onPlaybackStateSyncNeeded?.invoke(false)
                        }
                    } else {
                        isCurrentlyPlaying = false
                    }
                }
                setOnCompletionListener {
                    if (hasError || !isPrepared) return@setOnCompletionListener
                    endFadeJob?.cancel()
                    endFadeJob = null
                    isCurrentlyPlaying = false
                    playWhenPrepared = false
                    currentPositionMillis = 0L
                    onTrackCompleted()
                }
                setOnErrorListener { mp, _, _ ->
                    if (isPrepared) {
                        try {
                            val pos = mp.currentPosition.toLong()
                            if (pos >= 0L) currentPositionMillis = pos
                        } catch (_: Exception) {}
                    }
                    val shouldResumePlaying = isCurrentlyPlaying || playWhenPrepared

                    hasError = true
                    isPreparing = false
                    isPrepared = false
                    isCurrentlyPlaying = false
                    playWhenPrepared = false

                    releaseMediaPlayerInternal(mp)

                    if (shouldResumePlaying) {
                        if (!recoveryAttempted) {
                            recoveryAttempted = true
                            playDeviceMedia(track, currentPositionMillis, autoPlay = true)
                        } else if (currentAllowSynthFallback) {
                            playSynthesizedTrack(track, currentPositionMillis)
                        } else {
                            onPlaybackStateSyncNeeded?.invoke(false)
                            onMediaError?.invoke(track, "File audio tidak ditemukan atau izin penyimpanan dicabut.")
                        }
                    } else {
                        onPlaybackStateSyncNeeded?.invoke(false)
                    }
                    true
                }
                prepareAsync()
            }
            mediaPlayer = player
        } catch (_: Exception) {
            isPreparing = false
            isPrepared = false
            hasError = true
            releaseMediaPlayerInternal(mediaPlayer)
            if (autoPlay && currentAllowSynthFallback) {
                playSynthesizedTrack(track, startPositionMs)
            } else {
                onPlaybackStateSyncNeeded?.invoke(false)
                if (!currentAllowSynthFallback) {
                    onMediaError?.invoke(track, "File audio tidak dapat diakses atau telah dipindahkan.")
                }
            }
        }
    }

    private fun releaseMediaPlayerInternal(mp: MediaPlayer?) {
        audioEffectsController.release()
        try {
            mp?.setOnCompletionListener(null)
            mp?.setOnErrorListener(null)
            mp?.setOnPreparedListener(null)
            mp?.reset()
            mp?.release()
        } catch (_: Exception) {}
        if (mp == mediaPlayer || mp == null) {
            mediaPlayer = null
        }
        try {
            currentPfd?.close()
        } catch (_: Exception) {}
        currentPfd = null
    }

    private fun releaseSynthInternal() {
        synthJob?.cancel()
        synthJob = null
        audioEffectsController.release()
        try {
            synthTrack?.pause()
            synthTrack?.flush()
            synthTrack?.stop()
            synthTrack?.release()
        } catch (_: Exception) {}
        synthTrack = null
    }

    private fun playSynthesizedTrack(track: Track, startPositionMs: Long) {
        releaseSynthInternal()
        val sampleRate = 44100
        val bufferSize = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ) * 2

        val trackOut = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        synthTrack = trackOut
        // Do NOT attach HAL AudioFX to synthTrack; avoids double processing and volume loss
        audioEffectsController.release()

        synthTrack?.play()
        isCurrentlyPlaying = true
        playWhenPrepared = true
        startEndOfTrackFadeMonitor()
        startSynthLoop(track, startPositionMs)
    }

    private fun startSynthLoop(track: Track, startPositionMs: Long) {
        synthJob?.cancel()
        val sampleRate = 44100
        val chordProgressions = when (track.synthScaleType) {
            1 -> listOf(220.0, 261.63, 329.63, 392.0)   // Energetic A minor 7th
            2 -> listOf(144.0, 216.0, 288.0, 432.0)    // 432Hz sleep resonance
            3 -> listOf(261.63, 329.63, 392.0, 523.25) // Acoustic C Major
            else -> listOf(196.0, 246.94, 293.66, 369.99) // Chill G Major
        }

        synthDspProcessor.resetGainImmediate(1.0f)

        synthJob = scope.launch {
            val chunkSamples = 2048
            val floatStereo = FloatArray(chunkSamples * 2)
            val pcmBuffer = ShortArray(chunkSamples * 2)
            var phase = 0.0
            val startTime = System.currentTimeMillis() - startPositionMs
            val rawDuration = track.durationMs
            val totalDuration = if (rawDuration > 1000L) rawDuration else 180000L

            while (isActive && isCurrentlyPlaying) {
                val elapsed = System.currentTimeMillis() - startTime
                currentPositionMillis = elapsed

                if (elapsed >= totalDuration) {
                    endFadeJob?.cancel()
                    endFadeJob = null
                    isCurrentlyPlaying = false
                    playWhenPrepared = false
                    currentPositionMillis = 0L
                    launch(Dispatchers.Main) { onTrackCompleted() }
                    break
                }

                val chordIdx = ((elapsed / 2500) % chordProgressions.size).toInt()
                val baseFreq = chordProgressions[chordIdx]
                val subFreq = baseFreq / 2.0

                val vol = effectiveVolume
                if (isExtraAudioProcessingEnabled) {
                    synthDspProcessor.configure(dspConfig, vol)
                }

                for (i in 0 until chunkSamples) {
                    val t = (phase + i) / sampleRate
                    val sample1 = sin(2.0 * Math.PI * baseFreq * t) * 0.4
                    val sample2 = sin(2.0 * Math.PI * (baseFreq * 1.5) * t) * 0.25
                    val sampleSub = sin(2.0 * Math.PI * subFreq * t) * 0.2
                    val lfo = (sin(2.0 * Math.PI * 0.5 * t) + 1.0) * 0.5
                    val raw = ((sample1 + sample2 + sampleSub) * (0.6 + 0.4 * lfo)).toFloat()
                    if (isExtraAudioProcessingEnabled) {
                        floatStereo[i * 2] = raw
                        floatStereo[i * 2 + 1] = raw
                    } else {
                        // Direct clean normal audio path with safe anti-clipping bound (<= 0.98f)
                        val clean = (raw * vol).coerceIn(-0.98f, 0.98f)
                        floatStereo[i * 2] = clean
                        floatStereo[i * 2 + 1] = clean
                    }
                }

                if (isExtraAudioProcessingEnabled) {
                    synthDspProcessor.processStereoInterleaved(floatStereo, chunkSamples)
                }

                for (i in 0 until chunkSamples * 2) {
                    pcmBuffer[i] = (floatStereo[i] * 32767.0f).coerceIn(-32768f, 32767f).toInt().toShort()
                }

                phase += chunkSamples
                try {
                    val written = synthTrack?.write(pcmBuffer, 0, pcmBuffer.size) ?: -1
                    if (written < 0) {
                        if (isActive && isCurrentlyPlaying) {
                            isCurrentlyPlaying = false
                            playWhenPrepared = false
                            launch(Dispatchers.Main) { onPlaybackStateSyncNeeded?.invoke(false) }
                        }
                        break
                    }
                } catch (_: Exception) {
                    if (isActive && isCurrentlyPlaying) {
                        isCurrentlyPlaying = false
                        playWhenPrepared = false
                        launch(Dispatchers.Main) { onPlaybackStateSyncNeeded?.invoke(false) }
                    }
                    break
                }
                delay(15)
            }
        }
    }

    fun resume(fallbackPositionMs: Long = -1L) {
        val track = currentPlayingTrack ?: return

        if (fallbackPositionMs > 0L && (currentPositionMillis == 0L || (mediaPlayer == null && synthTrack == null))) {
            currentPositionMillis = fallbackPositionMs
        }

        recalculateGainStaging()
        triggerFadeIn(durationMs = 180L)

        mediaPlayer?.let { mp ->
            if (isPrepared && !hasError) {
                try {
                    if (mp.isPlaying) {
                        applyVolume()
                        isCurrentlyPlaying = true
                        playWhenPrepared = true
                        startEndOfTrackFadeMonitor()
                        return
                    }
                    applyVolume()
                    mp.start()
                    if (mp.isPlaying) {
                        isCurrentlyPlaying = true
                        playWhenPrepared = true
                        startEndOfTrackFadeMonitor()
                        return
                    }
                } catch (_: Exception) {}
                try {
                    val pos = mp.currentPosition.toLong()
                    if (pos > 0L) currentPositionMillis = pos
                } catch (_: Exception) {}
                releaseMediaPlayerInternal(mp)
                isPrepared = false
                isPreparing = false
            } else if (isPreparing && !hasError) {
                playWhenPrepared = true
                isCurrentlyPlaying = true
                startEndOfTrackFadeMonitor()
                return
            }
        }

        synthTrack?.let { st ->
            try {
                if (st.state == AudioTrack.STATE_INITIALIZED) {
                    st.play()
                    isCurrentlyPlaying = true
                    playWhenPrepared = true
                    startEndOfTrackFadeMonitor()
                    startSynthLoop(track, currentPositionMillis)
                    return
                }
            } catch (_: Exception) {}
            releaseSynthInternal()
        }

        val resumePos = currentPositionMillis.coerceAtLeast(fallbackPositionMs.coerceAtLeast(0L))
        playTrack(track, resumePos, allowSynthFallback = currentAllowSynthFallback)
    }

    fun pause() {
        fadeInJob?.cancel()
        endFadeJob?.cancel()
        endFadeJob = null
        playWhenPrepared = false
        isCurrentlyPlaying = false
        mediaPlayer?.let { mp ->
            try {
                if (isPrepared && !hasError) {
                    val pos = mp.currentPosition.toLong()
                    if (pos >= 0L) {
                        currentPositionMillis = pos
                    }
                    if (mp.isPlaying) {
                        mp.pause()
                    }
                }
            } catch (_: Exception) {}
        }
        synthJob?.cancel()
        synthJob = null
        try {
            synthTrack?.pause()
        } catch (_: Exception) {}
    }

    fun stop() {
        fadeInJob?.cancel()
        endFadeJob?.cancel()
        endFadeJob = null
        normRampJob?.cancel()
        playWhenPrepared = false
        isCurrentlyPlaying = false
        isPrepared = false
        isPreparing = false
        hasError = false
        playbackFadeMultiplier = 1.0f
        endOfTrackFadeMultiplier = 1.0f
        activeEndFadeWindowMs = END_FADE_MAX_WINDOW_MS
        endFadeEntryMultiplier = 1.0f
        releaseMediaPlayerInternal(mediaPlayer)
        releaseSynthInternal()
    }

    fun clearTrackAndStop() {
        stop()
        currentPlayingTrack = null
        currentPositionMillis = 0L
        recoveryAttempted = false
    }

    fun seekTo(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        currentPositionMillis = safePos
        val trackDur = duration
        if (trackDur > 0L) {
            resetEndOfTrackFadeForPosition(
                durationMs = trackDur,
                positionMs = safePos,
                entryMultiplier = 1.0f
            )
        }
        mediaPlayer?.let { mp ->
            if (isPrepared && !hasError) {
                try {
                    mp.seekTo(safePos.toInt())
                } catch (_: Exception) {}
            }
        }
        if (synthJob != null && currentPlayingTrack != null) {
            synthJob?.cancel()
            if (synthTrack != null && synthTrack?.state == AudioTrack.STATE_INITIALIZED) {
                startSynthLoop(currentPlayingTrack!!, safePos)
            } else {
                playSynthesizedTrack(currentPlayingTrack!!, safePos)
            }
        }
        if (isCurrentlyPlaying) {
            startEndOfTrackFadeMonitor()
        }
    }

    fun setUserVolume(volume: Float) {
        userVolume = volume.coerceIn(0.0f, 1.0f)
        applyVolume()
    }

    fun setHearingSafety(enabled: Boolean, maxSafeCapPercent: Int) {
        isHearingSafetyActive = enabled
        hearingSafetyCap = (maxSafeCapPercent / 100.0f).coerceIn(0.3f, 1.0f)
        applyVolume()
    }

    fun setFadeMultiplier(multiplier: Float) {
        sleepFadeMultiplier = multiplier.coerceIn(0.0f, 1.0f)
        applyVolume()
    }

    fun setAutoEndFadeSuppressed(suppressed: Boolean) {
        if (isAutoEndFadeSuppressed == suppressed) return
        isAutoEndFadeSuppressed = suppressed
        if (suppressed) {
            endFadeJob?.cancel()
            endFadeJob = null
            endOfTrackFadeMultiplier = 1.0f
            applyVolume()
        } else if (isCurrentlyPlaying) {
            startEndOfTrackFadeMonitor()
        }
    }

    fun setLoudnessNormalization(enabled: Boolean, targetLufs: Float) {
        isLoudnessNormalizationActive = enabled && isExtraAudioProcessingEnabled
        targetLoudnessLufs = targetLufs
        val staging = recalculateGainStaging()
        rampNormalizationMultiplier(
            target = if (isLoudnessNormalizationActive) staging.linearMultiplier else 1.0f,
            durationMs = 120L
        )
    }

    fun setBalancedPlusConfig(
        profileMode: AudioProfileMode,
        vocalClarityEnabled: Boolean,
        dynamicControlEnabled: Boolean,
        truePeakLimiterEnabled: Boolean,
        customPresetName: String? = null,
        bassBoostLevel: Int = 0
    ) {
        dspConfig = BalancedPlusDspPipeline.buildSafeConfig(
            profileMode = profileMode,
            vocalClarityEnabled = vocalClarityEnabled,
            dynamicControlEnabled = dynamicControlEnabled,
            truePeakLimiterEnabled = truePeakLimiterEnabled,
            customPresetName = customPresetName,
            bassBoostLevel = bassBoostLevel
        )
        if (isExtraAudioProcessingEnabled) {
            audioEffectsController.applyConfig(dspConfig)
        } else {
            audioEffectsController.release()
        }
        val staging = recalculateGainStaging()
        rampNormalizationMultiplier(
            target = if (isExtraAudioProcessingEnabled && isLoudnessNormalizationActive) staging.linearMultiplier else 1.0f,
            durationMs = 100L
        )
    }

    private fun applyVolume() {
        val vol = effectiveVolume
        try {
            mediaPlayer?.setVolume(vol, vol)
        } catch (_: Exception) {}
    }

    companion object {
        const val END_FADE_MAX_WINDOW_MS = 15_000L
        const val END_FADE_TARGET_MULTIPLIER = 0.20f
        private const val END_FADE_TICK_MS = 50L

        fun computeEndOfTrackFadeMultiplier(
            durationMs: Long,
            positionMs: Long,
            activeFadeWindowMs: Long = END_FADE_MAX_WINDOW_MS,
            entryMultiplier: Float = 1.0f
        ): Float {
            if (durationMs <= 0L) return 1.0f
            val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)
            val windowMs = activeFadeWindowMs.coerceIn(1L, END_FADE_MAX_WINDOW_MS)
            if (remainingMs >= windowMs) return 1.0f
            val progress = (1.0f - (remainingMs.toFloat() / windowMs.toFloat())).coerceIn(0.0f, 1.0f)
            val startMul = entryMultiplier.coerceIn(END_FADE_TARGET_MULTIPLIER, 1.0f)
            return (startMul - (startMul - END_FADE_TARGET_MULTIPLIER) * progress)
                .coerceIn(END_FADE_TARGET_MULTIPLIER, 1.0f)
        }
    }
}
