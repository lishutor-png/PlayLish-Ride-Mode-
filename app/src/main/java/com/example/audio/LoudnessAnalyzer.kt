package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * EBU R128 / ITU-R BS.1770-4 streaming loudness and 4x oversampled True Peak analyzer.
 *
 * Memory design:
 * - Processes decoded PCM chunks incrementally in O(1) sample buffer memory.
 * - Never loads a whole track into RAM.
 * - Runs strictly on background dispatchers when invoked from repositories/ViewModels.
 */
object LoudnessAnalyzer {

    const val REFERENCE_LUFS: Float = -16.0f
    const val DEFAULT_TRUE_PEAK_CEILING_DBTP: Float = -1.0f
    private const val ABSOLUTE_GATE_LUFS: Double = -70.0
    private const val RELATIVE_GATE_OFFSET_LU: Double = -10.0
    private const val MAX_DECODE_WALL_MS: Long = 4500L
    private const val MAX_ANALYZED_SECONDS: Int = 90

    data class LoudnessResult(
        val integratedLufs: Float,
        val truePeakDbtp: Float,
        val samplePeakDbfs: Float,
        val crestFactorDb: Float,
        val recommendedReplayGainDb: Float,
        val analyzedSamples: Long
    )

    private class BiquadFilter(
        private val b0: Double,
        private val b1: Double,
        private val b2: Double,
        private val a1: Double,
        private val a2: Double
    ) {
        private var z1 = 0.0
        private var z2 = 0.0

        fun process(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
    }

    /**
     * Exact ITU-R BS.1770-4 K-weighting filter pair computed via bilinear transform
     * for arbitrary sample rates (44.1 kHz, 48 kHz, 96 kHz, etc.).
     */
    private fun createKWeightingPair(sampleRate: Int): Pair<BiquadFilter, BiquadFilter> {
        val fs = sampleRate.coerceAtLeast(8000).toDouble()

        // Stage 1: High-shelf pre-filter (+3.99984 dB, f0 = 1681.974 Hz, Q = 0.707175)
        val dbGain = 3.999843853973347
        val f0Shelf = 1681.974450955533
        val qShelf = 0.7071752369554196
        val vH = 10.0.pow(dbGain / 20.0)
        val vB = vH.pow(0.4996667741545416)
        val kShelf = tan(PI * f0Shelf / fs)
        val a0Shelf = 1.0 + kShelf / qShelf + kShelf * kShelf
        val s1 = BiquadFilter(
            b0 = (vH + vB * kShelf / qShelf + kShelf * kShelf) / a0Shelf,
            b1 = 2.0 * (kShelf * kShelf - vH) / a0Shelf,
            b2 = (vH - vB * kShelf / qShelf + kShelf * kShelf) / a0Shelf,
            a1 = 2.0 * (kShelf * kShelf - 1.0) / a0Shelf,
            a2 = (1.0 - kShelf / qShelf + kShelf * kShelf) / a0Shelf
        )

        // Stage 2: RLB High-pass weighting filter (f0 = 38.13547 Hz, Q = 0.500327)
        val f0Hp = 38.13547087602444
        val qHp = 0.5003270373238773
        val kHp = tan(PI * f0Hp / fs)
        val a0Hp = 1.0 + kHp / qHp + kHp * kHp
        val s2 = BiquadFilter(
            b0 = 1.0 / a0Hp,
            b1 = -2.0 / a0Hp,
            b2 = 1.0 / a0Hp,
            a1 = 2.0 * (kHp * kHp - 1.0) / a0Hp,
            a2 = (1.0 - kHp / qHp + kHp * kHp) / a0Hp
        )

        return s1 to s2
    }

    /**
     * Stateful streaming accumulator for EBU R128 loudness and 4x True Peak.
     * Consumes arbitrarily sized chunks in constant memory.
     */
    class StreamingAccumulator(
        val sampleRate: Int,
        val channelCount: Int
    ) {
        private val channels = channelCount.coerceIn(1, 2)
        private val stage1 = Array(channels) { createKWeightingPair(sampleRate).first }
        private val stage2 = Array(channels) { createKWeightingPair(sampleRate).second }

        private val subBlockSize = (sampleRate / 10).coerceAtLeast(1) // 100 ms sub-block
        private val subBlockMeanSq = DoubleArray(4) // 4x100 ms = 400 ms gating block
        private var subBlockIndex = 0
        private var filledSubBlocks = 0
        private var currentSubBlockEnergy = 0.0
        private var currentSubBlockCount = 0

        private val blockEnergies = ArrayList<Double>(256)
        private var totalEnergySum = 0.0
        var totalFramesProcessed: Long = 0L
            private set

        private var maxSamplePeak = 0.0
        private var maxTruePeak = 0.0

        // 4-point history per channel for 4x cubic Catmull-Rom oversampled True Peak
        private val hist0 = DoubleArray(channels)
        private val hist1 = DoubleArray(channels)
        private val hist2 = DoubleArray(channels)
        private var histFilled = 0

        fun feedInterleavedSamples(samples: FloatArray, frameCount: Int, strideChannels: Int = channels) {
            val chUsed = minOf(channels, strideChannels.coerceAtLeast(1))
            for (f in 0 until frameCount) {
                val base = f * strideChannels
                var frameEnergy = 0.0

                for (c in 0 until chUsed) {
                    val raw = samples[base + c].toDouble().coerceIn(-2.0, 2.0)
                    val absRaw = abs(raw)
                    if (absRaw > maxSamplePeak) maxSamplePeak = absRaw
                    if (absRaw > maxTruePeak) maxTruePeak = absRaw

                    // 4x oversampled True Peak interpolation (phase 0.25, 0.50, 0.75)
                    if (histFilled >= 3) {
                        val p0 = hist0[c]
                        val p1 = hist1[c]
                        val p2 = hist2[c]
                        val p3 = raw
                        for (phase in 1..3) {
                            val t = phase * 0.25
                            val t2 = t * t
                            val t3 = t2 * t
                            val interp = 0.5 * (
                                (2.0 * p1) +
                                (-p0 + p2) * t +
                                (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2 +
                                (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t3
                            )
                            val absInterp = abs(interp)
                            if (absInterp > maxTruePeak) maxTruePeak = absInterp
                        }
                    }
                    hist0[c] = hist1[c]
                    hist1[c] = hist2[c]
                    hist2[c] = raw

                    val k1 = stage1[c].process(raw)
                    val k2 = stage2[c].process(k1)
                    val sq = k2 * k2
                    // Mono audio routed to stereo playback contributes equally to L+R perceived power
                    frameEnergy += if (chUsed == 1) sq * 2.0 else sq
                }

                if (histFilled < 3) histFilled++
                totalEnergySum += frameEnergy
                totalFramesProcessed++

                currentSubBlockEnergy += frameEnergy
                currentSubBlockCount++

                if (currentSubBlockCount >= subBlockSize) {
                    subBlockMeanSq[subBlockIndex] = currentSubBlockEnergy / currentSubBlockCount.toDouble()
                    subBlockIndex = (subBlockIndex + 1) % 4
                    if (filledSubBlocks < 4) filledSubBlocks++
                    if (filledSubBlocks == 4) {
                        val blockMean = (subBlockMeanSq[0] + subBlockMeanSq[1] +
                            subBlockMeanSq[2] + subBlockMeanSq[3]) / 4.0
                        blockEnergies.add(blockMean)
                    }
                    currentSubBlockEnergy = 0.0
                    currentSubBlockCount = 0
                }
            }
        }

        fun finish(referenceLufs: Float = REFERENCE_LUFS): LoudnessResult {
            val integratedLufsDouble: Double = if (blockEnergies.isNotEmpty()) {
                // Step 1: Absolute gate (-70 LUFS)
                val absGated = blockEnergies.filter { z ->
                    z > 1e-12 && (-0.691 + 10.0 * log10(z)) > ABSOLUTE_GATE_LUFS
                }
                if (absGated.isEmpty()) {
                    ABSOLUTE_GATE_LUFS
                } else {
                    val ungatedMean = absGated.average()
                    val relativeThreshold = -0.691 + 10.0 * log10(ungatedMean) + RELATIVE_GATE_OFFSET_LU
                    // Step 2: Relative gate (-10 LU below ungated average)
                    val relGated = absGated.filter { z ->
                        (-0.691 + 10.0 * log10(z)) > relativeThreshold
                    }
                    if (relGated.isEmpty()) {
                        -0.691 + 10.0 * log10(ungatedMean)
                    } else {
                        -0.691 + 10.0 * log10(relGated.average())
                    }
                }
            } else if (totalFramesProcessed > 0L) {
                val meanSq = (totalEnergySum / totalFramesProcessed.toDouble()).coerceAtLeast(1e-12)
                (-0.691 + 10.0 * log10(meanSq)).coerceIn(ABSOLUTE_GATE_LUFS, 0.0)
            } else {
                ABSOLUTE_GATE_LUFS
            }

            val lufs = integratedLufsDouble.toFloat().coerceIn(-70.0f, 0.0f)
            val truePeakDbtp = (20.0 * log10(max(maxTruePeak, 1e-6))).toFloat().coerceIn(-70.0f, 6.0f)
            val samplePeakDbfs = (20.0 * log10(max(maxSamplePeak, 1e-6))).toFloat().coerceIn(-70.0f, 6.0f)

            val rmsDbfs = if (totalFramesProcessed > 0L) {
                // Approximate unweighted RMS relative to peak for crest factor reporting
                val approxRms = sqrt((totalEnergySum / (totalFramesProcessed.toDouble() * 2.0)).coerceAtLeast(1e-12))
                (20.0 * log10(approxRms)).toFloat()
            } else -70.0f
            val crestDb = (samplePeakDbfs - rmsDbfs).coerceAtLeast(0.0f)

            val desiredGain = if (lufs <= -65.0f) 0.0f else (referenceLufs - lufs)
            val clampedGain = desiredGain.coerceIn(-12.0f, 6.0f)

            return LoudnessResult(
                integratedLufs = lufs,
                truePeakDbtp = truePeakDbtp,
                samplePeakDbfs = samplePeakDbfs,
                crestFactorDb = crestDb,
                recommendedReplayGainDb = clampedGain,
                analyzedSamples = totalFramesProcessed
            )
        }
    }

    /**
     * Pure-Kotlin helper for analyzing stereo or mono PCM buffers (ideal for unit tests).
     */
    fun analyzePcm(
        interleavedSamples: FloatArray,
        sampleRate: Int,
        channelCount: Int,
        referenceLufs: Float = REFERENCE_LUFS
    ): LoudnessResult {
        val acc = StreamingAccumulator(sampleRate, channelCount)
        val totalFrames = interleavedSamples.size / channelCount.coerceAtLeast(1)
        val chunkFrames = 2048
        var offset = 0
        val temp = FloatArray(chunkFrames * channelCount.coerceAtLeast(1))
        while (offset < totalFrames) {
            val frames = minOf(chunkFrames, totalFrames - offset)
            System.arraycopy(interleavedSamples, offset * channelCount, temp, 0, frames * channelCount)
            acc.feedInterleavedSamples(temp, frames, channelCount)
            offset += frames
        }
        return acc.finish(referenceLufs)
    }

    /**
     * Streams decoded PCM from an Android Uri using MediaExtractor + MediaCodec in bounded chunks.
     * Never allocates the full song in RAM and enforces a strict wall-time budget.
     */
    fun analyzeUriStreaming(
        context: Context,
        uri: Uri,
        knownDurationMs: Long = 0L,
        referenceLufs: Float = REFERENCE_LUFS
    ): LoudnessResult? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var pfd: ParcelFileDescriptor? = null

        try {
            var dataSourceReady = false
            if (uri.scheme == "content") {
                try {
                    pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    pfd?.fileDescriptor?.let { fd ->
                        extractor.setDataSource(fd)
                        dataSourceReady = true
                    }
                } catch (_: Exception) {}
            }
            if (!dataSourceReady) {
                extractor.setDataSource(context, uri, null)
            }

            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (audioTrackIndex == -1 || trackFormat == null) return null

            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return null
            val formatDurationUs = if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
                trackFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                knownDurationMs * 1000L
            }

            extractor.selectTrack(audioTrackIndex)
            // Skip leading silence if song is long
            if (formatDurationUs > 20_000_000L) {
                extractor.seekTo(5_000_000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            var sampleRate = if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else 44100
            var channelCount = if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            } else 2

            var accumulator = StreamingAccumulator(sampleRate, channelCount.coerceAtMost(2))
            var scratchFloats = FloatArray(8192)
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val wallStartMs = System.currentTimeMillis()
            val maxSamplesLimit = sampleRate.toLong() * MAX_ANALYZED_SECONDS

            while (!outputDone && accumulator.totalFramesProcessed < maxSamplesLimit) {
                if (System.currentTimeMillis() - wallStartMs > MAX_DECODE_WALL_MS) break

                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(5000L)
                    if (inIndex >= 0) {
                        val inBuf = codec.getInputBuffer(inIndex)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inIndex,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                                codec.queueInputBuffer(inIndex, 0, sampleSize, ptsUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 5000L)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFmt = codec.outputFormat
                        val newSr = if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                        } else sampleRate
                        val newCh = if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        } else channelCount
                        if (newSr != sampleRate || newCh != channelCount) {
                            sampleRate = newSr
                            channelCount = newCh
                            accumulator = StreamingAccumulator(sampleRate, channelCount.coerceAtMost(2))
                        }
                    }
                    outIndex >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIndex)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            scratchFloats = feedBufferToAccumulator(
                                pcmBytes = outBuf,
                                byteCount = bufferInfo.size,
                                channelCount = channelCount,
                                accumulator = accumulator,
                                scratch = scratchFloats
                            )
                        }
                        val eos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        codec.releaseOutputBuffer(outIndex, false)
                        if (eos) outputDone = true
                    }
                }
            }

            if (accumulator.totalFramesProcessed < sampleRate / 4) return null
            return accumulator.finish(referenceLufs)
        } catch (_: Throwable) {
            return null
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
        }
    }

    private fun feedBufferToAccumulator(
        pcmBytes: ByteBuffer,
        byteCount: Int,
        channelCount: Int,
        accumulator: StreamingAccumulator,
        scratch: FloatArray
    ): FloatArray {
        val bytesPerFrame = 2 * channelCount
        val frameCount = byteCount / bytesPerFrame
        if (frameCount <= 0) return scratch

        val needed = frameCount * channelCount
        val floatBuf = if (scratch.size < needed) FloatArray(needed) else scratch
        val shortBuf = pcmBytes.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        for (i in 0 until needed) {
            floatBuf[i] = shortBuf.get(i) / 32768.0f
        }
        accumulator.feedInterleavedSamples(floatBuf, frameCount, strideChannels = channelCount)
        return floatBuf
    }
}
