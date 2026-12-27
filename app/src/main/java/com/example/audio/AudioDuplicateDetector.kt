package com.example.audio

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.data.model.Track
import com.example.data.storage.TrackStorage
import com.example.data.storage.TrackStorage.AudioFingerprintRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max

enum class DuplicateMatchReason {
    EXACT_FILE_SHA256,
    IDENTICAL_AUDIO_STREAM,
    ACOUSTIC_FINGERPRINT
}

data class DuplicateMatchResult(
    val existingTrackTitle: String,
    val existingTrackId: String?,
    val reason: DuplicateMatchReason
)

data class CandidateFingerprintDraft(
    val uri: String,
    val fileSizeBytes: Long,
    val lastModifiedMs: Long,
    val durationMs: Long,
    val fileSha256: String?,
    val audioStreamSha256: String?,
    val acousticSignature: String?
)

sealed class DuplicateCheckOutcome {
    data class Duplicate(val match: DuplicateMatchResult) : DuplicateCheckOutcome()
    data class Unique(val draft: CandidateFingerprintDraft) : DuplicateCheckOutcome()
}

class AudioDuplicateDetector(
    private val context: Context,
    private val storage: TrackStorage,
    var acousticFingerprintingEnabled: Boolean = true,
    private val inMemoryOnly: Boolean = false
) {
    private val cache = ConcurrentHashMap<String, AudioFingerprintRecord>()
    private val loadMutex = Mutex()
    private val saveMutex = Mutex()

    @Volatile
    private var isLoaded = false
    @Volatile
    private var isDirty = false

    suspend fun ensureLoaded() {
        if (isLoaded) return
        loadMutex.withLock {
            if (!isLoaded) {
                if (!inMemoryOnly) {
                    val loaded = storage.loadAudioFingerprints()
                    cache.putAll(loaded)
                }
                isLoaded = true
            }
        }
    }

    fun getCachedRecord(trackId: String): AudioFingerprintRecord? = cache[trackId]

    suspend fun registerAcceptedTrack(track: Track, draft: CandidateFingerprintDraft) {
        ensureLoaded()
        cache[track.id] = AudioFingerprintRecord(
            trackId = track.id,
            uri = track.uri ?: draft.uri,
            fileSizeBytes = draft.fileSizeBytes,
            lastModifiedMs = draft.lastModifiedMs,
            durationMs = track.durationMs.takeIf { it > 0L } ?: draft.durationMs,
            fileSha256 = draft.fileSha256,
            audioStreamSha256 = draft.audioStreamSha256,
            acousticSignature = draft.acousticSignature,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        isDirty = true
    }

    suspend fun removeRecord(trackId: String) {
        ensureLoaded()
        if (cache.remove(trackId) != null) {
            isDirty = true
            flushCache()
        }
    }

    suspend fun clearAllRecords() {
        saveMutex.withLock {
            cache.clear()
            isDirty = false
            isLoaded = true
            if (!inMemoryOnly) {
                storage.saveAudioFingerprints(emptyMap())
            }
        }
    }

    suspend fun flushCache() {
        if (inMemoryOnly || !isDirty) return
        saveMutex.withLock {
            if (isDirty) {
                storage.saveAudioFingerprints(HashMap(cache))
                isDirty = false
            }
        }
    }

    /**
     * Incrementally computes and caches checksums & fingerprints on a background thread
     * for existing tracks in the collection without blocking playback or UI.
     */
    suspend fun indexTracksIncrementally(tracks: List<Track>) = withContext(Dispatchers.IO) {
        ensureLoaded()
        var newlyIndexedCount = 0

        for (track in tracks) {
            if (!currentCoroutineContext().isActive) break
            val uriStr = track.uri ?: continue
            val existing = cache[track.id]

            val stats = readUriStats(Uri.parse(uriStr))
            val alreadyComplete = existing != null &&
                existing.fileSha256 != null &&
                existing.audioStreamSha256 != null &&
                (!acousticFingerprintingEnabled || existing.acousticSignature != null) &&
                (stats.sizeBytes <= 0L || existing.fileSizeBytes == stats.sizeBytes) &&
                (stats.lastModifiedMs <= 0L || existing.lastModifiedMs == stats.lastModifiedMs)

            if (alreadyComplete) continue

            computeAndCacheForTrackInternal(
                track = track,
                needFileSha = existing?.fileSha256 == null ||
                    (stats.sizeBytes > 0L && existing.fileSizeBytes != stats.sizeBytes),
                needStreamSha = existing?.audioStreamSha256 == null,
                needAcoustic = acousticFingerprintingEnabled && existing?.acousticSignature == null,
                cachedRecord = existing,
                stats = stats
            )
            newlyIndexedCount++
            if (newlyIndexedCount % 10 == 0) {
                flushCache()
            }
            // Yield gently so large libraries never stutter UI or audio decoding
            delay(25L)
        }

        flushCache()
    }

    /**
     * Checks an existing Track (e.g. from MediaStore scan) against existing library + current batch.
     */
    suspend fun checkExistingModelForDuplicate(
        candidateTrack: Track,
        existingTracks: List<Track>,
        batchTracks: List<Pair<Track, CandidateFingerprintDraft>>
    ): DuplicateCheckOutcome = withContext(Dispatchers.IO) {
        val uriStr = candidateTrack.uri ?: return@withContext DuplicateCheckOutcome.Unique(
            CandidateFingerprintDraft(
                uri = "",
                fileSizeBytes = -1L,
                lastModifiedMs = -1L,
                durationMs = candidateTrack.durationMs,
                fileSha256 = null,
                audioStreamSha256 = null,
                acousticSignature = null
            )
        )
        checkUriForDuplicate(
            candidateUri = Uri.parse(uriStr),
            knownDurationMs = candidateTrack.durationMs,
            existingTracks = existingTracks,
            batchTracks = batchTracks
        )
    }

    /**
     * Three-tier duplicate verification for an audio URI:
     * 1) Exact byte content SHA-256 (even if filename differs)
     * 2) Container-stripped elementary audio stream SHA-256 (detects identical audio with different metadata/artwork)
     * 3) Acoustic fingerprint (detects re-encoded / different bitrate copies without false positives)
     */
    suspend fun checkUriForDuplicate(
        candidateUri: Uri,
        knownDurationMs: Long,
        existingTracks: List<Track>,
        batchTracks: List<Pair<Track, CandidateFingerprintDraft>>
    ): DuplicateCheckOutcome = withContext(Dispatchers.IO) {
        ensureLoaded()

        val durationMs = if (knownDurationMs > 0L) knownDurationMs else extractDurationQuick(candidateUri)
        val stats = readUriStats(candidateUri)

        // --- Tier 1: Exact File Content SHA-256 ---
        val fileHashResult = computeFileSha256(candidateUri)
        val candidateFileSha = fileHashResult?.sha256Hex
        val actualFileSize = if (fileHashResult != null && fileHashResult.byteCount > 0L) {
            fileHashResult.byteCount
        } else {
            stats.sizeBytes
        }

        if (candidateFileSha != null) {
            // Check current batch first
            batchTracks.firstOrNull { (_, draft) ->
                draft.fileSha256 != null && draft.fileSha256 == candidateFileSha
            }?.let { (track, _) ->
                return@withContext DuplicateCheckOutcome.Duplicate(
                    DuplicateMatchResult(
                        existingTrackTitle = track.title,
                        existingTrackId = track.id,
                        reason = DuplicateMatchReason.EXACT_FILE_SHA256
                    )
                )
            }

            // Check existing tracks
            for (existing in existingTracks) {
                val rec = getOrComputeTrackHashes(
                    track = existing,
                    needFileSha = true,
                    needStreamSha = false,
                    needAcoustic = false
                )
                if (rec?.fileSha256 != null && rec.fileSha256 == candidateFileSha) {
                    return@withContext DuplicateCheckOutcome.Duplicate(
                        DuplicateMatchResult(
                            existingTrackTitle = existing.title,
                            existingTrackId = existing.id,
                            reason = DuplicateMatchReason.EXACT_FILE_SHA256
                        )
                    )
                }
            }
        }

        // --- Tier 2: Container-Stripped Audio Stream SHA-256 (same audio, different tags/artwork) ---
        val candidateStreamSha = computeAudioStreamSha256(candidateUri)
        if (candidateStreamSha != null) {
            batchTracks.firstOrNull { (_, draft) ->
                draft.audioStreamSha256 != null && draft.audioStreamSha256 == candidateStreamSha
            }?.let { (track, _) ->
                return@withContext DuplicateCheckOutcome.Duplicate(
                    DuplicateMatchResult(
                        existingTrackTitle = track.title,
                        existingTrackId = track.id,
                        reason = DuplicateMatchReason.IDENTICAL_AUDIO_STREAM
                    )
                )
            }

            for (existing in existingTracks) {
                if (!areDurationsRoughlyCompatible(durationMs, existing.durationMs, toleranceMs = 10_000L)) {
                    continue
                }
                val rec = getOrComputeTrackHashes(
                    track = existing,
                    needFileSha = false,
                    needStreamSha = true,
                    needAcoustic = false
                )
                if (rec?.audioStreamSha256 != null && rec.audioStreamSha256 == candidateStreamSha) {
                    return@withContext DuplicateCheckOutcome.Duplicate(
                        DuplicateMatchResult(
                            existingTrackTitle = existing.title,
                            existingTrackId = existing.id,
                            reason = DuplicateMatchReason.IDENTICAL_AUDIO_STREAM
                        )
                    )
                }
            }
        }

        // --- Tier 3: Acoustic Audio Fingerprinting (isolated advanced check) ---
        val candidateAcoustic = if (acousticFingerprintingEnabled) {
            AcousticFingerprintEngine.extractSignatureFromUri(context, candidateUri, durationMs)
        } else null

        if (candidateAcoustic != null) {
            batchTracks.firstOrNull { (_, draft) ->
                AcousticFingerprintEngine.isAcousticMatch(
                    signatureA = candidateAcoustic,
                    signatureB = draft.acousticSignature,
                    durationMsA = durationMs,
                    durationMsB = draft.durationMs
                )
            }?.let { (track, _) ->
                return@withContext DuplicateCheckOutcome.Duplicate(
                    DuplicateMatchResult(
                        existingTrackTitle = track.title,
                        existingTrackId = track.id,
                        reason = DuplicateMatchReason.ACOUSTIC_FINGERPRINT
                    )
                )
            }

            for (existing in existingTracks) {
                val maxDur = max(durationMs, existing.durationMs)
                val acousticTolerance = max(5000L, (maxDur * 0.06).toLong())
                if (!areDurationsRoughlyCompatible(durationMs, existing.durationMs, acousticTolerance)) {
                    continue
                }
                val rec = getOrComputeTrackHashes(
                    track = existing,
                    needFileSha = false,
                    needStreamSha = false,
                    needAcoustic = true
                )
                if (AcousticFingerprintEngine.isAcousticMatch(
                        signatureA = candidateAcoustic,
                        signatureB = rec?.acousticSignature,
                        durationMsA = durationMs,
                        durationMsB = existing.durationMs
                    )
                ) {
                    return@withContext DuplicateCheckOutcome.Duplicate(
                        DuplicateMatchResult(
                            existingTrackTitle = existing.title,
                            existingTrackId = existing.id,
                            reason = DuplicateMatchReason.ACOUSTIC_FINGERPRINT
                        )
                    )
                }
            }
        }

        DuplicateCheckOutcome.Unique(
            CandidateFingerprintDraft(
                uri = candidateUri.toString(),
                fileSizeBytes = actualFileSize,
                lastModifiedMs = stats.lastModifiedMs,
                durationMs = durationMs,
                fileSha256 = candidateFileSha,
                audioStreamSha256 = candidateStreamSha,
                acousticSignature = candidateAcoustic
            )
        )
    }

    /**
     * Checks whether two already-registered Tracks represent duplicate audio content
     * (used as defense-in-depth for playlists without modifying user database).
     */
    suspend fun areExistingTracksDuplicates(trackA: Track, trackB: Track): Boolean = withContext(Dispatchers.IO) {
        if (trackA.id == trackB.id) return@withContext true
        ensureLoaded()
        val recA = getOrComputeTrackHashes(trackA, needFileSha = true, needStreamSha = true, needAcoustic = false)
            ?: return@withContext false
        val recB = getOrComputeTrackHashes(trackB, needFileSha = true, needStreamSha = true, needAcoustic = false)
            ?: return@withContext false

        if (recA.fileSha256 != null && recA.fileSha256 == recB.fileSha256) return@withContext true
        if (recA.audioStreamSha256 != null && recA.audioStreamSha256 == recB.audioStreamSha256) return@withContext true

        if (acousticFingerprintingEnabled &&
            areDurationsRoughlyCompatible(
                trackA.durationMs,
                trackB.durationMs,
                max(5000L, (max(trackA.durationMs, trackB.durationMs) * 0.06).toLong())
            )
        ) {
            val acA = getOrComputeTrackHashes(trackA, needFileSha = false, needStreamSha = false, needAcoustic = true)
            val acB = getOrComputeTrackHashes(trackB, needFileSha = false, needStreamSha = false, needAcoustic = true)
            if (AcousticFingerprintEngine.isAcousticMatch(
                    acA?.acousticSignature,
                    acB?.acousticSignature,
                    trackA.durationMs,
                    trackB.durationMs
                )
            ) {
                return@withContext true
            }
        }
        false
    }

    private suspend fun getOrComputeTrackHashes(
        track: Track,
        needFileSha: Boolean,
        needStreamSha: Boolean,
        needAcoustic: Boolean
    ): AudioFingerprintRecord? {
        val uriStr = track.uri ?: return null
        val existing = cache[track.id]
        val hasFile = !needFileSha || existing?.fileSha256 != null
        val hasStream = !needStreamSha || existing?.audioStreamSha256 != null
        val hasAcoustic = !needAcoustic || existing?.acousticSignature != null

        if (existing != null && hasFile && hasStream && hasAcoustic) {
            return existing
        }

        val uri = Uri.parse(uriStr)
        val stats = readUriStats(uri)
        return computeAndCacheForTrackInternal(
            track = track,
            needFileSha = needFileSha && (existing?.fileSha256 == null),
            needStreamSha = needStreamSha && (existing?.audioStreamSha256 == null),
            needAcoustic = needAcoustic && (existing?.acousticSignature == null),
            cachedRecord = existing,
            stats = stats
        )
    }

    private fun computeAndCacheForTrackInternal(
        track: Track,
        needFileSha: Boolean,
        needStreamSha: Boolean,
        needAcoustic: Boolean,
        cachedRecord: AudioFingerprintRecord?,
        stats: UriStats
    ): AudioFingerprintRecord? {
        val uriStr = track.uri ?: return cachedRecord
        val uri = Uri.parse(uriStr)

        var fileSha = cachedRecord?.fileSha256
        var fileSize = if (stats.sizeBytes > 0L) stats.sizeBytes else (cachedRecord?.fileSizeBytes ?: -1L)
        if (needFileSha) {
            val res = computeFileSha256(uri)
            if (res != null) {
                fileSha = res.sha256Hex
                if (res.byteCount > 0L) fileSize = res.byteCount
            }
        }

        var streamSha = cachedRecord?.audioStreamSha256
        if (needStreamSha) {
            streamSha = computeAudioStreamSha256(uri) ?: streamSha
        }

        var acoustic = cachedRecord?.acousticSignature
        if (needAcoustic && acousticFingerprintingEnabled) {
            acoustic = AcousticFingerprintEngine.extractSignatureFromUri(context, uri, track.durationMs) ?: acoustic
        }

        val updated = AudioFingerprintRecord(
            trackId = track.id,
            uri = uriStr,
            fileSizeBytes = fileSize,
            lastModifiedMs = if (stats.lastModifiedMs > 0L) stats.lastModifiedMs else (cachedRecord?.lastModifiedMs ?: -1L),
            durationMs = track.durationMs,
            fileSha256 = fileSha,
            audioStreamSha256 = streamSha,
            acousticSignature = acoustic,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        cache[track.id] = updated
        isDirty = true
        return updated
    }

    private fun areDurationsRoughlyCompatible(durA: Long, durB: Long, toleranceMs: Long): Boolean {
        if (durA <= 0L || durB <= 0L) return true
        return abs(durA - durB) <= toleranceMs
    }

    private data class UriStats(val sizeBytes: Long, val lastModifiedMs: Long)

    private fun readUriStats(uri: Uri): UriStats {
        var size = -1L
        var mtime = -1L
        try {
            if (uri.scheme == "file" && uri.path != null) {
                val f = File(uri.path!!)
                if (f.exists()) {
                    return UriStats(f.length(), f.lastModified())
                }
            }
            context.contentResolver.query(
                uri,
                arrayOf(
                    OpenableColumns.SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                    val mtimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    if (mtimeIdx >= 0 && !cursor.isNull(mtimeIdx)) {
                        mtime = cursor.getLong(mtimeIdx)
                    }
                }
            }
        } catch (_: Exception) {}
        return UriStats(size, mtime)
    }

    private fun extractDurationQuick(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {}
        }
    }

    data class FileHashResult(val sha256Hex: String, val byteCount: Long)

    private fun computeFileSha256(uri: Uri): FileHashResult? {
        return try {
            val stream: InputStream? = if (uri.scheme == "file" && uri.path != null) {
                val f = File(uri.path!!)
                if (f.exists() && f.canRead()) FileInputStream(f) else null
            } else {
                context.contentResolver.openInputStream(uri)
            }
            stream?.use { sha256FromStream(it) }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Uses Android's MediaExtractor to hash only the demuxed compressed audio packets,
     * stripping ID3/MP4/Vorbis tags and embedded cover artwork.
     */
    private fun computeAudioStreamSha256(uri: Uri): String? {
        val extractor = MediaExtractor()
        var pfd: ParcelFileDescriptor? = null
        return try {
            var set = false
            if (uri.scheme == "content") {
                try {
                    pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    pfd?.fileDescriptor?.let { fd ->
                        extractor.setDataSource(fd)
                        set = true
                    }
                } catch (_: Exception) {}
            }
            if (!set) {
                extractor.setDataSource(context, uri, null)
            }

            var audioIdx = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioIdx = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioIdx == -1 || audioFormat == null) return null

            extractor.selectTrack(audioIdx)
            val digest = MessageDigest.getInstance("SHA-256")
            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: ""
            val sr = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0
            val ch = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 0
            digest.update("$mime|$sr|$ch".toByteArray(Charsets.UTF_8))

            val buffer = ByteBuffer.allocate(256 * 1024)
            val chunk = ByteArray(256 * 1024)
            var sampleCount = 0

            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                if (size > 0) {
                    val toRead = size.coerceAtMost(chunk.size)
                    buffer.rewind()
                    buffer.get(chunk, 0, toRead)
                    digest.update(chunk, 0, toRead)
                    sampleCount++
                }
                if (!extractor.advance()) break
            }

            if (sampleCount == 0) return null
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {}
            try {
                pfd?.close()
            } catch (_: Exception) {}
        }
    }

    companion object {
        /**
         * Streaming SHA-256 over any InputStream using a bounded 64 KB buffer.
         */
        fun sha256FromStream(input: InputStream): FileHashResult {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            var totalBytes = 0L
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
                totalBytes += read
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            return FileHashResult(hex, totalBytes)
        }
    }
}
