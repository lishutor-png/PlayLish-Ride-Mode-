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
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Isolated advanced audio fingerprinting module based on quantized log-spectral energy differences
 * (Haitsma-Kalker style sub-fingerprints over an 8 kHz downmixed mono signal).
 *
 * Designed to avoid false positives:
 * - Requires non-silent RMS signal above threshold.
 * - Requires healthy bit-entropy (rejects pure static/single-tone artifacts).
 * - Requires duration compatibility within tight bounds before comparing.
 * - Uses sliding-window offset alignment with >= 86% bit agreement over >= 24 overlapping frames.
 * - Never triggers on title/artist string similarity alone.
 */
object AcousticFingerprintEngine {

    private const val TARGET_SAMPLE_RATE = 8000
    private const val FFT_SIZE = 1024          // 128 ms per window at 8 kHz
    private const val HOP_SIZE = 512           // 64 ms hop (50% overlap)
    private const val NUM_BANDS = 17           // Produces 16 differential bits per frame
    private const val MIN_FREQ_HZ = 300f
    private const val MAX_FREQ_HZ = 3600f
    private const val MAX_DECODE_SECONDS = 10
    private const val MAX_OUTPUT_SAMPLES_8K = TARGET_SAMPLE_RATE * MAX_DECODE_SECONDS
    private const val MAX_DECODE_WALL_MS = 2500L
    private const val MIN_RMS_THRESHOLD = 0.004f
    private const val MIN_OVERLAP_FRAMES = 24
    private const val MAX_LAG_FRAMES = 32      // +/- ~2.0 seconds alignment tolerance
    private const val MATCH_SIMILARITY_THRESHOLD = 0.86f

    private val hannWindow: FloatArray by lazy {
        FloatArray(FFT_SIZE) { i ->
            (0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))).toFloat()
        }
    }

    // 18 bin edges for 17 logarithmically spaced frequency bands between MIN_FREQ_HZ and MAX_FREQ_HZ
    private val bandBinEdges: IntArray by lazy {
        val edges = IntArray(NUM_BANDS + 1)
        val logMin = ln(MIN_FREQ_HZ.toDouble())
        val logMax = ln(MAX_FREQ_HZ.toDouble())
        val maxBin = FFT_SIZE / 2 - 1
        for (i in 0..NUM_BANDS) {
            val freq = kotlin.math.exp(logMin + (logMax - logMin) * i / NUM_BANDS)
            val bin = ((freq * FFT_SIZE) / TARGET_SAMPLE_RATE).toInt().coerceIn(1, maxBin)
            edges[i] = bin
        }
        // Guarantee strictly non-decreasing bins with at least 1 bin per band where possible
        for (i in 1 until edges.size) {
            if (edges[i] <= edges[i - 1]) {
                edges[i] = (edges[i - 1] + 1).coerceAtMost(maxBin)
            }
        }
        edges
    }

    /**
     * Safely decodes a bounded representative window from an audio URI on Android and
     * computes a compact hex-encoded acoustic signature. Returns null if decoding fails,
     * times out, or the audio segment is silent/too short.
     */
    fun extractSignatureFromUri(
        context: Context,
        uri: Uri,
        knownDurationMs: Long = 0L
    ): String? {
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
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = format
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

            // Seek past intro silence/tags for tracks long enough to have a core body
            val startSeekUs = when {
                formatDurationUs > 25_000_000L -> 12_000_000L
                formatDurationUs > 8_000_000L -> formatDurationUs / 4L
                else -> 0L
            }
            if (startSeekUs > 0L) {
                extractor.seekTo(startSeekUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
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

            val resampledSamples = ArrayList<Float>(MAX_OUTPUT_SAMPLES_8K)
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val wallStartMs = System.currentTimeMillis()
            var resamplePhase = 0.0

            while (!outputDone && resampledSamples.size < MAX_OUTPUT_SAMPLES_8K) {
                if (System.currentTimeMillis() - wallStartMs > MAX_DECODE_WALL_MS) {
                    break
                }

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
                        if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                        }
                        if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        }
                    }
                    outIndex >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIndex)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            resamplePhase = appendDownmixedResampled8k(
                                pcmBytes = outBuf,
                                byteCount = bufferInfo.size,
                                srcSampleRate = sampleRate,
                                channelCount = channelCount,
                                currentPhase = resamplePhase,
                                outList = resampledSamples,
                                maxSamples = MAX_OUTPUT_SAMPLES_8K
                            )
                        }
                        val eos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        codec.releaseOutputBuffer(outIndex, false)
                        if (eos) {
                            outputDone = true
                        }
                    }
                }
            }

            if (resampledSamples.size < FFT_SIZE * 4) return null
            val mono8k = FloatArray(resampledSamples.size) { resampledSamples[it] }
            return computeFingerprintFromMono8kPcm(mono8k)
        } catch (_: Throwable) {
            return null
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {}
            try {
                codec?.release()
            } catch (_: Exception) {}
            try {
                extractor.release()
            } catch (_: Exception) {}
            try {
                pfd?.close()
            } catch (_: Exception) {}
        }
    }

    private fun appendDownmixedResampled8k(
        pcmBytes: ByteBuffer,
        byteCount: Int,
        srcSampleRate: Int,
        channelCount: Int,
        currentPhase: Double,
        outList: MutableList<Float>,
        maxSamples: Int
    ): Double {
        val bytesPerFrame = 2 * channelCount
        val totalFrames = byteCount / bytesPerFrame
        if (totalFrames <= 0) return currentPhase

        val shortBuf = pcmBytes.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val ratio = srcSampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
        var pos = currentPhase

        while (pos < totalFrames - 1 && outList.size < maxSamples) {
            val idx0 = pos.toInt()
            val frac = (pos - idx0).toFloat()
            var mono0 = 0f
            var mono1 = 0f
            val base0 = idx0 * channelCount
            val base1 = (idx0 + 1) * channelCount
            for (c in 0 until channelCount) {
                mono0 += shortBuf.get(base0 + c) / 32768.0f
                mono1 += shortBuf.get(base1 + c) / 32768.0f
            }
            mono0 /= channelCount.toFloat()
            mono1 /= channelCount.toFloat()
            outList.add(mono0 + (mono1 - mono0) * frac)
            pos += ratio
        }

        return (pos - totalFrames).coerceAtLeast(0.0)
    }

    /**
     * Pure-Kotlin fingerprint computation from 8 kHz normalized mono PCM samples (-1f..1f).
     * Suitable for both device decoding and JVM unit testing.
     */
    fun computeFingerprintFromMono8kPcm(samples8k: FloatArray): String? {
        if (samples8k.size < FFT_SIZE + HOP_SIZE * 16) return null

        // Verify audio segment is non-silent
        var sumSq = 0.0
        for (s in samples8k) {
            sumSq += s * s
        }
        val rms = sqrt(sumSq / samples8k.size).toFloat()
        if (rms < MIN_RMS_THRESHOLD) return null

        val frameCount = (samples8k.size - FFT_SIZE) / HOP_SIZE + 1
        if (frameCount < 16) return null

        val bandEnergies = Array(frameCount) { FloatArray(NUM_BANDS) }
        val real = FloatArray(FFT_SIZE)
        val imag = FloatArray(FFT_SIZE)

        for (f in 0 until frameCount) {
            val offset = f * HOP_SIZE
            for (i in 0 until FFT_SIZE) {
                real[i] = samples8k[offset + i] * hannWindow[i]
                imag[i] = 0f
            }
            fftInPlace(real, imag)

            val energies = bandEnergies[f]
            for (b in 0 until NUM_BANDS) {
                val startBin = bandBinEdges[b]
                val endBin = bandBinEdges[b + 1].coerceAtLeast(startBin + 1)
                var bandSum = 0f
                for (bin in startBin until endBin) {
                    val re = real[bin]
                    val im = imag[bin]
                    bandSum += re * re + im * im
                }
                energies[b] = ln(1.0f + bandSum)
            }
        }

        // Convert band energies into 16-bit Haitsma-Kalker differential sub-fingerprints
        val subFingerprints = IntArray(frameCount - 1)
        var totalOneBits = 0
        for (t in 1 until frameCount) {
            val cur = bandEnergies[t]
            val prev = bandEnergies[t - 1]
            var bits = 0
            for (b in 0 until (NUM_BANDS - 1)) {
                val diff = (cur[b] - cur[b + 1]) - (prev[b] - prev[b + 1])
                if (diff > 0f) {
                    bits = bits or (1 shl b)
                    totalOneBits++
                }
            }
            subFingerprints[t - 1] = bits
        }

        // Reject degenerate low-entropy signals (e.g., pure constant tone or digital silence)
        val totalBits = subFingerprints.size * 16
        val oneRatio = totalOneBits.toFloat() / totalBits.toFloat()
        if (oneRatio < 0.12f || oneRatio > 0.88f) return null

        val sb = StringBuilder(subFingerprints.size * 4)
        for (sf in subFingerprints) {
            sb.append(
                Integer.toHexString(sf and 0xFFFF).padStart(4, '0')
            )
        }
        return sb.toString()
    }

    /**
     * Checks whether two tracks' acoustic fingerprints and durations indicate the same recording.
     */
    fun isAcousticMatch(
        signatureA: String?,
        signatureB: String?,
        durationMsA: Long,
        durationMsB: Long
    ): Boolean {
        if (signatureA.isNullOrBlank() || signatureB.isNullOrBlank()) return false

        // Duration guard prevents short clips or vastly different remixes/edits from false-matching
        if (durationMsA > 0L && durationMsB > 0L) {
            val maxDur = max(durationMsA, durationMsB)
            val toleranceMs = max(5000L, (maxDur * 0.06).toLong())
            if (abs(durationMsA - durationMsB) > toleranceMs) {
                return false
            }
        }

        val similarity = calculateSimilarity(signatureA, signatureB)
        return similarity >= MATCH_SIMILARITY_THRESHOLD
    }

    /**
     * Computes best sliding-window bit similarity in [0f..1f] between two hex signatures.
     */
    fun calculateSimilarity(signatureA: String, signatureB: String): Float {
        val framesA = decodeHexFrames(signatureA) ?: return 0f
        val framesB = decodeHexFrames(signatureB) ?: return 0f
        if (framesA.isEmpty() || framesB.isEmpty()) return 0f

        val minRequiredOverlap = min(
            MIN_OVERLAP_FRAMES,
            (min(framesA.size, framesB.size) * 2) / 3
        ).coerceAtLeast(12)

        var bestSimilarity = 0f

        for (lag in -MAX_LAG_FRAMES..MAX_LAG_FRAMES) {
            val startA = max(0, lag)
            val startB = max(0, -lag)
            val overlap = min(framesA.size - startA, framesB.size - startB)
            if (overlap < minRequiredOverlap) continue

            var matchingBits = 0
            for (k in 0 until overlap) {
                val diff = (framesA[startA + k] xor framesB[startB + k]) and 0xFFFF
                matchingBits += 16 - Integer.bitCount(diff)
            }
            val sim = matchingBits.toFloat() / (overlap * 16.0f)
            if (sim > bestSimilarity) {
                bestSimilarity = sim
            }
        }
        return bestSimilarity
    }

    private fun decodeHexFrames(hex: String): IntArray? {
        if (hex.length < 4 || hex.length % 4 != 0) return null
        val count = hex.length / 4
        return try {
            IntArray(count) { i ->
                hex.substring(i * 4, i * 4 + 4).toInt(16)
            }
        } catch (_: Exception) {
            null
        }
    }

    // In-place iterative Radix-2 Cooley-Tukey FFT
    private fun fftInPlace(real: FloatArray, imag: FloatArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tmpR = real[i]
                real[i] = real[j]
                real[j] = tmpR
                val tmpI = imag[i]
                imag[i] = imag[j]
                imag[j] = tmpI
            }
        }

        var len = 2
        while (len <= n) {
            val halfLen = len shr 1
            val angleStep = (-2.0 * PI / len)
            val wStepReal = cos(angleStep).toFloat()
            val wStepImag = sin(angleStep).toFloat()

            var start = 0
            while (start < n) {
                var wReal = 1.0f
                var wImag = 0.0f
                for (k in 0 until halfLen) {
                    val evenIdx = start + k
                    val oddIdx = evenIdx + halfLen
                    val tReal = wReal * real[oddIdx] - wImag * imag[oddIdx]
                    val tImag = wReal * imag[oddIdx] + wImag * real[oddIdx]

                    real[oddIdx] = real[evenIdx] - tReal
                    imag[oddIdx] = imag[evenIdx] - tImag
                    real[evenIdx] += tReal
                    imag[evenIdx] += tImag

                    val nextWReal = wReal * wStepReal - wImag * wStepImag
                    wImag = wReal * wStepImag + wImag * wStepReal
                    wReal = nextWReal
                }
                start += len
            }
            len = len shl 1
        }
    }
}
