package com.example.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Hardware/HAL AudioFX attachment for MediaPlayer and AudioTrack sessions.
 * Applies:
 * - Android Equalizer (5-band safe levels for Balanced / Vocal / Balanced Plus)
 * - BassBoost (clamped safely)
 * - DynamicsProcessing on API 28+ (gentle 1.8:1 Dynamic Control MBC + -1.0 dBTP True Peak Limiter)
 *
 * Gracefully degrades if an audio HAL or test environment does not expose native AudioFX.
 */
class AndroidAudioEffectsController {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var boundSessionId: Int = -1

    @Volatile
    var isEffectsEnabled: Boolean = false
        private set

    fun setEffectsEnabled(enabled: Boolean) {
        isEffectsEnabled = enabled
        if (!enabled) {
            release()
        }
    }

    fun attachToSession(audioSessionId: Int, config: BalancedPlusDspPipeline.DspConfig) {
        if (!isEffectsEnabled) {
            release()
            return
        }
        if (audioSessionId <= 0) return

        if (boundSessionId != audioSessionId) {
            release()
            boundSessionId = audioSessionId
            try {
                equalizer = Equalizer(0, audioSessionId).apply { enabled = true }
            } catch (_: Throwable) {
                equalizer = null
            }
            try {
                bassBoost = BassBoost(0, audioSessionId).apply { enabled = true }
            } catch (_: Throwable) {
                bassBoost = null
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val dpConfig = DynamicsProcessing.Config.Builder(
                        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                        2,
                        true, 5,
                        true, 1,
                        true, 5,
                        true
                    ).build()
                    dynamicsProcessing = DynamicsProcessing(0, audioSessionId, dpConfig).apply {
                        enabled = true
                    }
                } catch (_: Throwable) {
                    dynamicsProcessing = null
                }
            }
        }

        applyConfig(config)
    }

    fun applyConfig(config: BalancedPlusDspPipeline.DspConfig) {
        if (!isEffectsEnabled) {
            release()
            return
        }
        // 1. Apply 5-band EQ safely
        equalizer?.let { eq ->
            try {
                val numBands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minLevel = range[0].toInt()
                val maxLevel = range[1].toInt().coerceAtMost(600) // Safe max +6.0 dB

                val anyGain = config.eqBandsDb.any { abs(it) > 0.05f }
                eq.enabled = anyGain

                for (b in 0 until numBands) {
                    val centerHz = eq.getCenterFreq(b.toShort()) / 1000f
                    val targetDb = interpolateBandGainDb(centerHz, config.eqBandsDb)
                    val mB = (targetDb * 100f).roundToInt().coerceIn(minLevel, maxLevel)
                    eq.setBandLevel(b.toShort(), mB.toShort())
                }
            } catch (_: Throwable) {}
        }

        // 2. Apply gentle clamped BassBoost
        bassBoost?.let { bb ->
            try {
                val strength = config.bassBoostLevel.coerceIn(0, 600).toShort()
                bb.enabled = strength > 0
                if (strength > 0 && bb.strengthSupported) {
                    bb.setStrength(strength)
                }
            } catch (_: Throwable) {}
        }

        // 3. Apply DynamicsProcessing on API 28+ (Light MBC + -1.0 dBTP True Peak Limiter)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            dynamicsProcessing?.let { dp ->
                try {
                    dp.enabled = config.dynamicControlEnabled || config.truePeakLimiterEnabled

                    // Gentle Dynamic Control MBC (1.8:1 ratio, threshold -18 dB, preserves dynamics)
                    val mbc = DynamicsProcessing.Mbc(true, config.dynamicControlEnabled, 1)
                    val mbcBand = DynamicsProcessing.MbcBand(
                        config.dynamicControlEnabled,
                        20000f,
                        15f,   // attack ms
                        120f,  // release ms
                        if (config.dynamicControlEnabled) 1.8f else 1.0f,
                        -18f,  // threshold dB
                        6f,    // knee width dB
                        -90f,  // noise gate threshold
                        1.0f,  // expander ratio
                        0.0f,  // pre-gain
                        if (config.dynamicControlEnabled) 0.5f else 0.0f // subtle makeup
                    )
                    mbc.setBand(0, mbcBand)
                    dp.setMbcAllChannelsTo(mbc)

                    // Transparent True Peak Limiter (-1.0 dBTP ceiling)
                    val limiter = DynamicsProcessing.Limiter(
                        true,
                        config.truePeakLimiterEnabled,
                        0,
                        1.0f,   // fast attack 1ms
                        60.0f,  // smooth release 60ms
                        10.0f,  // firm protection ratio
                        config.truePeakCeilingDbtp, // -1.0 dBTP ceiling
                        0.0f    // zero post-gain boost
                    )
                    dp.setLimiterAllChannelsTo(limiter)
                } catch (_: Throwable) {}
            }
        }
    }

    private fun interpolateBandGainDb(centerHz: Float, fiveBandDb: FloatArray): Float {
        val freqs = BalancedPlusDspPipeline.BAND_FREQUENCIES_HZ
        if (centerHz <= freqs[0]) return fiveBandDb[0]
        if (centerHz >= freqs[4]) return fiveBandDb[4]
        for (i in 0 until 4) {
            if (centerHz <= freqs[i + 1]) {
                val span = (freqs[i + 1] - freqs[i]).coerceAtLeast(1f)
                val t = (centerHz - freqs[i]) / span
                return fiveBandDb[i] + (fiveBandDb[i + 1] - fiveBandDb[i]) * t
            }
        }
        return 0f
    }

    fun release() {
        try { equalizer?.release() } catch (_: Throwable) {}
        try { bassBoost?.release() } catch (_: Throwable) {}
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try { dynamicsProcessing?.release() } catch (_: Throwable) {}
        }
        equalizer = null
        bassBoost = null
        dynamicsProcessing = null
        boundSessionId = -1
    }
}
