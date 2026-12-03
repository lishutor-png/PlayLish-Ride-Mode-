package com.example.audio

import com.example.data.model.AudioProfileMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Balanced Plus DSP Pipeline:
 * - EBU R128 (-16 LUFS default) gain staging with True Peak protection (-1.0 dBTP ceiling).
 * - Vocal Mode & Balanced Plus safe 5-band EQ profiles (zero excessive treble boost, toggleable).
 * - Optional light soft-knee Dynamic Control (1.8:1) preserving original dynamics.
 * - Smooth gain interpolation preventing track-transition volume spikes and preserving fade-in/out.
 * - Real-time stereo PCM DSP processor for AudioTrack streams and deterministic verification.
 */
object BalancedPlusDspPipeline {

    const val TRUE_PEAK_CEILING_DBTP: Float = -1.0f
    val TRUE_PEAK_CEILING_LINEAR: Float = 10.0.pow(TRUE_PEAK_CEILING_DBTP / 20.0).toFloat() // ~0.89125f

    const val MIN_SAFE_NORM_GAIN_DB: Float = -12.0f
    const val MAX_SAFE_NORM_GAIN_DB: Float = 6.0f
    const val MAX_SAFE_EQ_BAND_DB: Float = 4.5f
    const val MIN_SAFE_EQ_BAND_DB: Float = -6.0f

    val BAND_FREQUENCIES_HZ = floatArrayOf(60f, 230f, 910f, 3600f, 14000f)

    data class DspConfig(
        val profileMode: AudioProfileMode = AudioProfileMode.BALANCED_PLUS,
        val vocalClarityEnabled: Boolean = true,
        val dynamicControlEnabled: Boolean = true,
        val truePeakLimiterEnabled: Boolean = true,
        val truePeakCeilingDbtp: Float = TRUE_PEAK_CEILING_DBTP,
        val eqBandsDb: FloatArray = floatArrayOf(0f, 0f, 0f, 0f, 0f),
        val bassBoostLevel: Int = 200
    ) {
        val maxPositiveEqGainDb: Float
            get() = eqBandsDb.maxOrNull()?.coerceAtLeast(0f) ?: 0f
    }

    data class GainStagingResult(
        val appliedGainDb: Float,
        val linearMultiplier: Float,
        val peakProtected: Boolean,
        val predictedTruePeakDbtp: Float
    )

    /**
     * Resolves safe, bounded 5-band EQ gains (in dB) for the requested AudioProfileMode
     * or legacy EQ preset without allowing any preset to excessively boost treble or clip.
     */
    fun buildSafeConfig(
        profileMode: AudioProfileMode,
        vocalClarityEnabled: Boolean,
        dynamicControlEnabled: Boolean,
        truePeakLimiterEnabled: Boolean,
        customPresetName: String? = null,
        bassBoostLevel: Int = 200
    ): DspConfig {
        val safeBands: FloatArray = when (profileMode) {
            AudioProfileMode.BALANCED -> {
                // Natural sound character: flat reference response
                floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
            }
            AudioProfileMode.VOCAL -> {
                if (vocalClarityEnabled) {
                    // Light vocal clarity emphasis (1 kHz - 3.6 kHz), gentle sub cleanup, NO harsh high boost
                    floatArrayOf(-1.5f, 0.5f, 2.5f, 3.5f, -0.5f)
                } else {
                    floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
                }
            }
            AudioProfileMode.BALANCED_PLUS -> {
                val baseBands = when (customPresetName) {
                    "Sport Dynamic" -> floatArrayOf(2.5f, 1.5f, 0.5f, 2.0f, 1.5f)
                    "Bass Boost" -> floatArrayOf(4.0f, 2.5f, 0.0f, -0.5f, 0.5f)
                    "Treble" -> floatArrayOf(-1.0f, 0.0f, 1.5f, 3.0f, 2.5f)
                    "Vocal Focus" -> floatArrayOf(-1.5f, 0.5f, 2.5f, 3.5f, 0.0f)
                    "Sleep Soft" -> floatArrayOf(1.0f, 0.5f, -1.0f, -2.5f, -3.5f)
                    "Flat" -> floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
                    else -> {
                        if (vocalClarityEnabled) {
                            // Balanced Plus: controlled warmth + gentle vocal presence + smooth air
                            floatArrayOf(0.5f, 0.5f, 1.5f, 2.0f, 0.5f)
                        } else {
                            floatArrayOf(0.5f, 0.5f, 0.0f, 0.0f, 0.5f)
                        }
                    }
                }
                baseBands
            }
        }

        val clampedBands = FloatArray(5) { idx ->
            safeBands[idx].coerceIn(MIN_SAFE_EQ_BAND_DB, MAX_SAFE_EQ_BAND_DB)
        }

        // In Balanced & Vocal modes, bassBoost stays gentle; in Balanced Plus, capped safely
        val clampedBass = when (profileMode) {
            AudioProfileMode.BALANCED -> 0
            AudioProfileMode.VOCAL -> 0
            AudioProfileMode.BALANCED_PLUS -> bassBoostLevel.coerceIn(0, 600)
        }

        return DspConfig(
            profileMode = profileMode,
            vocalClarityEnabled = vocalClarityEnabled,
            dynamicControlEnabled = dynamicControlEnabled && profileMode == AudioProfileMode.BALANCED_PLUS,
            truePeakLimiterEnabled = truePeakLimiterEnabled,
            truePeakCeilingDbtp = TRUE_PEAK_CEILING_DBTP,
            eqBandsDb = clampedBands,
            bassBoostLevel = clampedBass
        )
    }

    /**
     * Computes safe EBU R128 loudness normalization gain with True Peak protection.
     * Never forces excessive volume boost or alters original files.
     */
    fun computeSafeGainStaging(
        normalizationEnabled: Boolean,
        targetLufs: Float,
        integratedLufs: Float?,
        legacyReplayGainDb: Float,
        truePeakDbtp: Float?,
        dspConfig: DspConfig
    ): GainStagingResult {
        if (!normalizationEnabled) {
            val rawPeak = truePeakDbtp ?: -1.0f
            return GainStagingResult(
                appliedGainDb = 0.0f,
                linearMultiplier = 1.0f,
                peakProtected = false,
                predictedTruePeakDbtp = rawPeak
            )
        }

        val rawDesiredDb = if (integratedLufs != null && integratedLufs > -65.0f) {
            targetLufs - integratedLufs
        } else {
            // Backward compatibility: legacy replayGainDb was relative to -14 LUFS; shift by (target - (-14))
            legacyReplayGainDb + (targetLufs - (-14.0f))
        }

        var safeGainDb = rawDesiredDb.coerceIn(MIN_SAFE_NORM_GAIN_DB, MAX_SAFE_NORM_GAIN_DB)

        // Account for mild EQ crest headroom when boosting
        val eqHeadroomDb = dspConfig.maxPositiveEqGainDb * 0.4f
        val measuredPeak = truePeakDbtp ?: -1.0f
        var peakProtected = false

        val predictedPeakBeforeLimit = measuredPeak + safeGainDb + eqHeadroomDb
        if (predictedPeakBeforeLimit > dspConfig.truePeakCeilingDbtp) {
            peakProtected = true
            if (dspConfig.truePeakLimiterEnabled) {
                // Allow at most 3.0 dB of transparent transient peak limiting headroom so quiet tracks
                // aren't crushed nor pushed into hard clipping.
                val maxGainWithTransparentLimiter =
                    (dspConfig.truePeakCeilingDbtp - measuredPeak - eqHeadroomDb + 3.0f)
                        .coerceAtLeast(MIN_SAFE_NORM_GAIN_DB)
                if (safeGainDb > maxGainWithTransparentLimiter) {
                    safeGainDb = maxGainWithTransparentLimiter
                }
            } else {
                // Without active limiter, strictly cap gain so true peak never crosses ceiling
                val strictMaxGain = (dspConfig.truePeakCeilingDbtp - measuredPeak - eqHeadroomDb)
                    .coerceAtLeast(MIN_SAFE_NORM_GAIN_DB)
                if (safeGainDb > strictMaxGain) {
                    safeGainDb = strictMaxGain
                }
            }
        }

        val linear = 10.0.pow(safeGainDb / 20.0).toFloat().coerceIn(0.25f, 2.0f)
        val finalPredictedPeak = if (dspConfig.truePeakLimiterEnabled) {
            min(measuredPeak + safeGainDb + eqHeadroomDb, dspConfig.truePeakCeilingDbtp)
        } else {
            measuredPeak + safeGainDb + eqHeadroomDb
        }

        return GainStagingResult(
            appliedGainDb = safeGainDb,
            linearMultiplier = linear,
            peakProtected = peakProtected,
            predictedTruePeakDbtp = finalPredictedPeak
        )
    }

    /**
     * Real-time stereo PCM DSP processor implementing:
     * 1) Smooth gain interpolation (anti-spike on track/preset changes)
     * 2) 5-band biquad EQ (60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 14 kHz)
     * 3) Optional light 1.8:1 soft-knee Dynamic Control compressor
     * 4) Transparent -1.0 dBTP True Peak Limiter with zero clipping guarantee
     */
    class Processor(private val sampleRate: Int = 44100) {
        private var biquads = Array(5) { StereoBiquad(sampleRate, BAND_FREQUENCIES_HZ[it], 0f) }
        private var currentConfig = DspConfig()

        // Smooth gain ramping state
        private var smoothedGain: Float = 1.0f
        private var targetGain: Float = 1.0f
        private val gainSmoothCoeff: Float = (1.0 - exp(-1.0 / (0.08 * sampleRate))).toFloat()

        // Light dynamic control state (1.8:1 above -18 dBFS, 15ms attack, 120ms release)
        private var compEnv: Float = 0.0f
        private val compAttack = exp(-1.0 / (0.015 * sampleRate)).toFloat()
        private val compRelease = exp(-1.0 / (0.120 * sampleRate)).toFloat()

        // Transparent True Peak Limiter state (0.8ms attack, 60ms release)
        private var limiterEnv: Float = 0.0f
        private val limAttack = exp(-1.0 / (0.0008 * sampleRate)).toFloat()
        private val limRelease = exp(-1.0 / (0.060 * sampleRate)).toFloat()

        var clippedSamplesCount: Long = 0L
            private set
        var maxOutputPeakLinear: Float = 0.0f
            private set

        fun configure(config: DspConfig, targetLinearGain: Float) {
            val bandsChanged = !config.eqBandsDb.contentEquals(currentConfig.eqBandsDb)
            currentConfig = config
            targetGain = targetLinearGain.coerceIn(0.0f, 2.5f)
            if (bandsChanged) {
                for (i in 0 until 5) {
                    biquads[i].updateGain(BAND_FREQUENCIES_HZ[i], config.eqBandsDb[i])
                }
            }
        }

        fun resetGainImmediate(linearGain: Float) {
            smoothedGain = linearGain.coerceIn(0.0f, 2.5f)
            targetGain = smoothedGain
        }

        fun resetMetrics() {
            clippedSamplesCount = 0L
            maxOutputPeakLinear = 0.0f
        }

        fun processStereoInterleaved(buffer: FloatArray, frameCount: Int) {
            val ceilingLinear = 10.0.pow(currentConfig.truePeakCeilingDbtp / 20.0).toFloat()
            val eqActive = currentConfig.eqBandsDb.any { abs(it) > 0.05f }
            val compActive = currentConfig.dynamicControlEnabled
            val limiterActive = currentConfig.truePeakLimiterEnabled

            for (f in 0 until frameCount) {
                // 1. Smooth gain transition (eliminates spikes on track or preset switches)
                smoothedGain += (targetGain - smoothedGain) * gainSmoothCoeff

                var l = buffer[f * 2] * smoothedGain
                var r = buffer[f * 2 + 1] * smoothedGain

                // 2. 5-band safe EQ
                if (eqActive) {
                    for (b in 0 until 5) {
                        val (outL, outR) = biquads[b].processStereo(l, r)
                        l = outL
                        r = outR
                    }
                }

                // 3. Optional Light Dynamic Control (1.8:1 soft-knee compressor, threshold -18 dBFS)
                if (compActive) {
                    val peakIn = max(abs(l), abs(r))
                    compEnv = if (peakIn > compEnv) {
                        compAttack * compEnv + (1f - compAttack) * peakIn
                    } else {
                        compRelease * compEnv + (1f - compRelease) * peakIn
                    }
                    val envDb = 20f * log10(max(compEnv, 1e-6f))
                    val thresholdDb = -18.0f
                    val kneeWidthDb = 6.0f
                    val ratio = 1.8f
                    val overDb = envDb - thresholdDb
                    val gainReductionDb = when {
                        2f * overDb < -kneeWidthDb -> 0f
                        2f * abs(overDb) <= kneeWidthDb -> {
                            val x = overDb + kneeWidthDb / 2f
                            ((1f / ratio - 1f) * x * x) / (2f * kneeWidthDb)
                        }
                        else -> (1f / ratio - 1f) * overDb
                    }
                    // Gentle makeup (+1.0 dB max) only if compression engaged gently
                    val compLinear = 10.0.pow((gainReductionDb + 0.8f) / 20.0).toFloat().coerceIn(0.5f, 1.1f)
                    l *= compLinear
                    r *= compLinear
                }

                // 4. True Peak Protection Limiter (-1.0 dBTP ceiling)
                if (limiterActive) {
                    val peak = max(abs(l), abs(r))
                    limiterEnv = if (peak > limiterEnv) {
                        limAttack * limiterEnv + (1f - limAttack) * peak
                    } else {
                        limRelease * limiterEnv + (1f - limRelease) * peak
                    }
                    val detector = max(peak, limiterEnv)
                    if (detector > ceilingLinear) {
                        val limGain = ceilingLinear / detector
                        l *= limGain
                        r *= limGain
                    }
                    // Final safety ceiling clamp guaranteeing 0 clipped samples
                    l = l.coerceIn(-ceilingLinear, ceilingLinear)
                    r = r.coerceIn(-ceilingLinear, ceilingLinear)
                }

                val outPeak = max(abs(l), abs(r))
                if (outPeak > maxOutputPeakLinear) maxOutputPeakLinear = outPeak
                if (outPeak > 1.0f) clippedSamplesCount++

                buffer[f * 2] = l
                buffer[f * 2 + 1] = r
            }
        }
    }

    private class StereoBiquad(
        private val sampleRate: Int,
        freqHz: Float,
        gainDb: Float,
        private val q: Double = 1.1
    ) {
        private var b0 = 1.0
        private var b1 = 0.0
        private var b2 = 0.0
        private var a1 = 0.0
        private var a2 = 0.0

        private var z1L = 0.0
        private var z2L = 0.0
        private var z1R = 0.0
        private var z2R = 0.0

        init {
            updateGain(freqHz, gainDb)
        }

        fun updateGain(freqHz: Float, gainDb: Float) {
            if (abs(gainDb) < 0.05f) {
                b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * min(freqHz.toDouble(), sampleRate * 0.45) / sampleRate
            val alpha = sin(w0) / (2.0 * q)
            val cosW0 = cos(w0)

            val a0 = 1.0 + alpha / a
            b0 = (1.0 + alpha * a) / a0
            b1 = (-2.0 * cosW0) / a0
            b2 = (1.0 - alpha * a) / a0
            a1 = (-2.0 * cosW0) / a0
            a2 = (1.0 - alpha / a) / a0
        }

        fun processStereo(inL: Float, inR: Float): Pair<Float, Float> {
            val xL = inL.toDouble()
            val yL = b0 * xL + z1L
            z1L = b1 * xL - a1 * yL + z2L
            z2L = b2 * xL - a2 * yL

            val xR = inR.toDouble()
            val yR = b0 * xR + z1R
            z1R = b1 * xR - a1 * yR + z2R
            z2R = b2 * xR - a2 * yR

            return yL.toFloat() to yR.toFloat()
        }
    }
}
