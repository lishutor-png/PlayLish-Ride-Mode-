package com.example.data.repository

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.data.lyrics.LyricsAutoLoader
import com.example.data.model.Playlist
import com.example.data.model.Track
import com.example.data.storage.TrackStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MusicRepository(private val context: Context) {

    private val storage = TrackStorage(context)
    val lyricsAutoLoader = LyricsAutoLoader(context)

    // No built-in default tracks: user imports their own audio or scans device
    fun getSampleTracks(): List<Track> = emptyList()

    suspend fun getSavedTracks(): List<Track> = storage.loadSavedTracks()

    suspend fun saveTracks(tracks: List<Track>) = storage.saveTracks(tracks)

    suspend fun getPlaylists(): List<Playlist> = storage.loadPlaylists()

    suspend fun savePlaylists(playlists: List<Playlist>) = storage.savePlaylists(playlists)

    suspend fun loadPlaybackState(): TrackStorage.PersistedPlaybackState? = storage.loadPlaybackState()

    suspend fun savePlaybackState(state: TrackStorage.PersistedPlaybackState) = storage.savePlaybackState(state)

    val trackStorage: TrackStorage get() = storage

    // Scans device MediaStore for audio files, filtering out any URIs locked inside the Vault
    suspend fun queryDeviceAudio(excludedUris: Set<String> = emptySet()): List<Track> = withContext(Dispatchers.IO) {
        val deviceTracks = mutableListOf<Track>()
        val contentResolver: ContentResolver = context.contentResolver
        val persistedFolders = storage.loadPersistedMusicFolders()

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.DATA)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        try {
            val cursor: Cursor? = contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            )

            cursor?.use {
                val idCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durationCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dataCol = it.getColumnIndex(MediaStore.Audio.Media.DATA)
                val albumIdCol = it.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val displayNameCol = it.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    it.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1

                while (it.moveToNext()) {
                    val id = it.getLong(idCol)
                    val title = it.getString(titleCol) ?: "Unknown Track"
                    val artist = it.getString(artistCol) ?: "Unknown Artist"
                    val album = it.getString(albumCol) ?: "Unknown Album"
                    val duration = it.getLong(durationCol)
                    val filePath = if (dataCol >= 0) it.getString(dataCol) ?: "" else ""
                    val albumId = if (albumIdCol >= 0) it.getLong(albumIdCol) else -1L
                    val mediaDisplayName = if (displayNameCol >= 0) it.getString(displayNameCol) else null
                    val relativePath = if (relPathCol >= 0) it.getString(relPathCol) else null

                    if (duration > 5000) { // filter out short notifications
                        val contentUri = Uri.withAppendedPath(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            id.toString()
                        )
                        val uri = contentUri.toString()

                        if (uri in excludedUris) {
                            continue
                        }

                        val sourceFile = mediaDisplayName?.takeIf { n -> n.isNotBlank() }
                            ?: java.io.File(filePath).name.takeIf { n -> n.isNotBlank() }

                        val extension = when {
                            !sourceFile.isNullOrBlank() && sourceFile.contains('.') ->
                                sourceFile.substringAfterLast('.').uppercase()
                            filePath.contains('.') ->
                                filePath.substringAfterLast('.').uppercase()
                            else -> "MP3"
                        }

                        val isHiRes = extension in listOf("FLAC", "WAV", "ALAC", "DSD", "AIFF")
                        val resolvedLyrics = lyricsAutoLoader.findMatchingLrcForFilePath(filePath)
                            ?: lyricsAutoLoader.findMatchingLrcForAudioUri(
                                audioUri = contentUri,
                                knownFileName = sourceFile ?: title,
                                persistedFolders = persistedFolders,
                                preferredRelativePath = relativePath
                            )
                        val albumArtUri = if (albumId > 0) {
                            android.content.ContentUris.withAppendedId(
                                Uri.parse("content://media/external/audio/albumart"),
                                albumId
                            ).toString()
                        } else {
                            findMatchingArtworkForFilePath(filePath)
                        }

                        deviceTracks.add(
                            Track(
                                id = "device_$id",
                                title = title,
                                artist = artist,
                                album = album,
                                durationMs = duration,
                                uri = uri,
                                format = extension,
                                sampleRateKHz = if (isHiRes) 96.0f else 44.1f,
                                bitDepth = if (isHiRes) 24 else 16,
                                bitrateKbps = if (isHiRes) 1411 else 320,
                                isHiRes = isHiRes,
                                rawLyrics = resolvedLyrics?.rawLyrics,
                                lyricsUri = resolvedLyrics?.lyricsUri,
                                sourceFileName = sourceFile,
                                isManualLyrics = false,
                                albumArtUri = albumArtUri,
                                category = "Perangkat",
                                accentColor = if (isHiRes) 0xFFFF6D00 else 0xFF00E5FF,
                                isDeviceFile = true,
                                replayGainDb = 0.0f,
                                loudnessAnalyzed = false
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {}

        deviceTracks
    }

    // Imports audio from a user selected Document URI with persistable permission
    suspend fun importAudioFromUri(
        uri: Uri,
        companionLyrics: String? = null,
        companionLyricsUri: String? = null,
        isVaultPrivate: Boolean = false
    ): Track? = withContext(Dispatchers.IO) {
        // Take persistable URI permission so it survives app restarts
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: Exception) {}

        val displayName = getFileNameFromUri(uri)
        val fallbackTitle = displayName
            .substringBeforeLast(".")
            .takeIf { it.isNotBlank() }
            ?: "Lagu Impor"
        val fallbackExt = displayName
            .substringAfterLast(".", "")
            .uppercase()
            .takeIf { it in listOf("MP3", "FLAC", "WAV", "ALAC", "AAC", "OGG", "OPUS", "M4A") }

        val readable = when (uri.scheme?.lowercase()) {
            "file", null -> {
                val f = java.io.File(uri.path ?: uri.toString())
                f.exists() && f.isFile && f.canRead() && f.length() > 0L
            }
            else -> {
                val viaFd = try {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize != 0L } ?: false
                } catch (_: Throwable) {
                    false
                }
                viaFd || try {
                    context.contentResolver.openInputStream(uri)?.use { it.read() != -1 } ?: false
                } catch (_: Throwable) {
                    false
                }
            }
        }
        if (!readable) return@withContext null

        val retriever = MediaMetadataRetriever()
        var metadataReady = false
        try {
            try {
                retriever.setDataSource(context, uri)
                metadataReady = true
            } catch (_: Exception) {
                try {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        retriever.setDataSource(pfd.fileDescriptor)
                        metadataReady = true
                    }
                } catch (_: Exception) {}
            }

            val title = (if (metadataReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) else null)
                ?.takeIf { it.isNotBlank() } ?: fallbackTitle
            val artist = (if (metadataReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) else null)
                ?.takeIf { it.isNotBlank() } ?: "Artis Impor"
            val album = (if (metadataReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) else null)
                ?.takeIf { it.isNotBlank() }
                ?: if (isVaultPrivate) "Koleksi Privat" else "Koleksi Impor"
            val durationStr = if (metadataReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) else null
            val duration = durationStr?.toLongOrNull()?.takeIf { it > 0L } ?: 180000L
            val bitrateStr = if (metadataReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE) else null
            val bitrateKbps = (bitrateStr?.toIntOrNull() ?: 320000) / 1000
            val mimeType = (if (metadataReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE) else null)
                ?: context.contentResolver.getType(uri)
                ?: "audio/mpeg"

            val format = fallbackExt ?: when {
                mimeType.contains("flac", ignoreCase = true) -> "FLAC"
                mimeType.contains("wav", ignoreCase = true) -> "WAV"
                mimeType.contains("alac", ignoreCase = true) -> "ALAC"
                mimeType.contains("ogg", ignoreCase = true) -> "OGG"
                mimeType.contains("aac", ignoreCase = true) -> "AAC"
                mimeType.contains("mp4", ignoreCase = true) || mimeType.contains("m4a", ignoreCase = true) -> "M4A"
                mimeType.contains("opus", ignoreCase = true) -> "OPUS"
                else -> "MP3"
            }

            val isHiRes = format in listOf("FLAC", "WAV", "ALAC", "DSD")
            val persistedFolders = storage.loadPersistedMusicFolders()
            val resolvedLrc = if (!companionLyrics.isNullOrBlank()) {
                LyricsAutoLoader.ResolvedLyrics(
                    rawLyrics = companionLyrics,
                    lyricsUri = companionLyricsUri ?: "",
                    matchedFileName = displayName
                )
            } else {
                lyricsAutoLoader.findMatchingLrcForAudioUri(
                    audioUri = uri,
                    knownFileName = displayName,
                    persistedFolders = persistedFolders
                )
            }

            // Extract embedded album art (APIC frame in ID3 / FLAC)
            val embeddedArt = if (metadataReady) {
                try { retriever.embeddedPicture } catch (_: Exception) { null }
            } else null

            val albumArtUri: String? = if (embeddedArt != null && embeddedArt.isNotEmpty()) {
                try {
                    val artDir = if (isVaultPrivate) {
                        java.io.File(context.filesDir, "vault_private/art_cache")
                    } else {
                        java.io.File(context.cacheDir, "album_art")
                    }
                    if (!artDir.exists()) artDir.mkdirs()
                    val artFile = java.io.File(artDir, "art_${System.currentTimeMillis()}_${(100..999).random()}.jpg")
                    artFile.writeBytes(embeddedArt)
                    artFile.toURI().toString()
                } catch (_: Exception) { null }
            } else {
                findMatchingArtworkForUri(uri)
            }

            Track(
                id = if (isVaultPrivate) {
                    "vault_${System.currentTimeMillis()}_${(100..999).random()}"
                } else {
                    "imported_${System.currentTimeMillis()}_${(100..999).random()}"
                },
                title = title,
                artist = artist,
                album = album,
                durationMs = duration,
                uri = uri.toString(),
                format = format,
                sampleRateKHz = if (isHiRes) 96.0f else 44.1f,
                bitDepth = if (isHiRes) 24 else 16,
                bitrateKbps = bitrateKbps.coerceAtLeast(128),
                isHiRes = isHiRes,
                rawLyrics = resolvedLrc?.rawLyrics,
                lyricsUri = resolvedLrc?.lyricsUri?.takeIf { it.isNotBlank() },
                sourceFileName = displayName.takeIf { it.isNotBlank() },
                isManualLyrics = false,
                albumArtUri = albumArtUri,
                category = if (isVaultPrivate) "Vault" else "Perangkat",
                accentColor = if (isVaultPrivate) 0xFFFF6D00 else 0xFF00E5FF,
                isDeviceFile = true,
                replayGainDb = 0.0f,
                loudnessAnalyzed = false,
                addedAtEpochMs = System.currentTimeMillis()
            )
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {}
        }
    }

    // Auto-detect .lrc lyrics file in the same folder with exact matching basename (case-insensitive)
    fun findMatchingLyricsForFilePath(filePath: String): String? {
        return lyricsAutoLoader.findMatchingLrcForFilePath(filePath)?.rawLyrics
    }

    // Auto-detect lyrics from matching .lrc when imported or loaded via URI
    fun findMatchingLyricsForUri(uri: Uri, fallbackTitle: String): String? {
        val folders = kotlinx.coroutines.runBlocking {
            storage.loadPersistedMusicFolders()
        }
        return lyricsAutoLoader.findMatchingLrcForAudioUri(
            audioUri = uri,
            knownFileName = fallbackTitle.takeIf { it.contains('.') },
            persistedFolders = folders
        )?.rawLyrics
    }

    suspend fun resolveMatchingLrcOutcomeForTrack(track: Track): LyricsAutoLoader.LrcLookupOutcome = withContext(Dispatchers.IO) {
        if (track.isManualLyrics) return@withContext LyricsAutoLoader.LrcLookupOutcome.NotFound

        val savedFolders = storage.loadPersistedMusicFolders()

        // 1. Re-read from previously stored LRC URI if available (no re-scan needed when still readable)
        val existingLrcUri = track.lyricsUri?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (existingLrcUri != null) {
            val refreshed = lyricsAutoLoader.readLyricsFromUri(existingLrcUri)
            if (!refreshed.isNullOrBlank()) {
                val parsed = com.example.data.model.LyricsParser.parse(refreshed)
                lyricsAutoLoader.recordDiagnostic(
                    "LRC_REUSE_URI",
                    "trackId=${track.id} lrcUri=$existingLrcUri lines=${parsed.size}"
                )
                return@withContext LyricsAutoLoader.LrcLookupOutcome.Found(
                    resolved = LyricsAutoLoader.ResolvedLyrics(
                        rawLyrics = refreshed,
                        lyricsUri = existingLrcUri.toString(),
                        matchedFileName = lyricsAutoLoader.getFileNameFromUri(existingLrcUri)
                    ),
                    lineCount = parsed.size,
                    isSynced = com.example.data.model.LyricsParser.isSynced(parsed)
                )
            }
        }

        // 2. Determine clean filename or title key (avoid numeric-only media IDs)
        val audioUri = track.uri?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val uriFileName = audioUri?.let { lyricsAutoLoader.getFileNameFromUri(it) }
            ?.takeIf { it.contains('.') || it.any(Char::isLetter) }
        val knownName = track.sourceFileName?.takeIf { it.isNotBlank() }
            ?: uriFileName
            ?: track.title

        if (audioUri != null) {
            val outcome = lyricsAutoLoader.findMatchingLrcForAudioUriDetailed(
                audioUri = audioUri,
                knownFileName = knownName,
                persistedFolders = savedFolders
            )
            if (outcome !is LyricsAutoLoader.LrcLookupOutcome.NotFound) {
                return@withContext outcome
            }
        }

        // 3. Fallback search directly across active granted SAF trees by strict basename
        val healthList = savedFolders.map { lyricsAutoLoader.inspectFolderHealth(it) }
        val activeTreeUris = healthList
            .filter { it.state == LyricsAutoLoader.FolderAccessState.ACTIVE }
            .mapNotNull { runCatching { Uri.parse(it.uriString) }.getOrNull() }

        val targetBase = LyricsAutoLoader.extractNormalizedBaseName(knownName)
        if (targetBase.isNotBlank() && activeTreeUris.isNotEmpty()) {
            val outcome = lyricsAutoLoader.findMatchingLrcInTreeUrisDetailed(
                targetBase = targetBase,
                treeUris = activeTreeUris,
                preferredSubPath = audioUri?.let { lyricsAutoLoader.extractRelativeFolderHint(it) }
            )
            if (outcome !is LyricsAutoLoader.LrcLookupOutcome.NotFound) {
                return@withContext outcome
            }
        }

        val brokenFolder = healthList.firstOrNull { it.state != LyricsAutoLoader.FolderAccessState.ACTIVE }
        if (brokenFolder != null) {
            return@withContext LyricsAutoLoader.LrcLookupOutcome.FolderPermissionIssue(brokenFolder)
        }
        LyricsAutoLoader.LrcLookupOutcome.NotFound
    }

    suspend fun resolveMatchingLrcForTrack(track: Track): LyricsAutoLoader.ResolvedLyrics? {
        return when (val outcome = resolveMatchingLrcOutcomeForTrack(track)) {
            is LyricsAutoLoader.LrcLookupOutcome.Found -> outcome.resolved
            else -> null
        }
    }

    suspend fun getSavedLrcFolderUris(): List<Uri> = withContext(Dispatchers.IO) {
        storage.loadLrcFolderTreeUris().mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
    }

    suspend fun inspectGrantedMusicFolders(): List<LyricsAutoLoader.GrantedFolderHealth> = withContext(Dispatchers.IO) {
        storage.loadPersistedMusicFolders().map { lyricsAutoLoader.inspectFolderHealth(it) }
    }

    suspend fun saveGrantedLrcFolderUri(treeUri: Uri): List<Uri> = withContext(Dispatchers.IO) {
        val persisted = lyricsAutoLoader.takePersistableReadPermission(treeUri)
        val displayName = lyricsAutoLoader.getTreeFolderDisplayName(treeUri)
        storage.addOrUpdateMusicFolder(
            TrackStorage.PersistedMusicFolder(
                uriString = treeUri.toString(),
                displayName = displayName,
                grantedAtEpochMs = System.currentTimeMillis(),
                persistedViaFramework = persisted
            )
        ).mapNotNull { runCatching { Uri.parse(it.uriString) }.getOrNull() }
    }

    suspend fun scanGrantedMusicFolder(treeUri: Uri): LyricsAutoLoader.FolderScanResult = withContext(Dispatchers.IO) {
        val persistedFolders = storage.loadPersistedMusicFolders()
        val entry = persistedFolders.find { it.uriString == treeUri.toString() }
            ?: TrackStorage.PersistedMusicFolder(
                uriString = treeUri.toString(),
                displayName = lyricsAutoLoader.getTreeFolderDisplayName(treeUri),
                persistedViaFramework = lyricsAutoLoader.hasPersistedReadPermission(treeUri)
            )
        lyricsAutoLoader.scanFolderTree(entry)
    }

    fun getFileNameFromUri(uri: Uri): String {
        val resolved = lyricsAutoLoader.getFileNameFromUri(uri)
        return resolved.ifBlank { "file_${System.currentTimeMillis()}" }
    }

    fun findMatchingArtworkForFilePath(filePath: String): String? {
        if (filePath.isBlank()) return null
        return try {
            val file = java.io.File(filePath)
            val parent = file.parentFile ?: return null
            val baseWithoutExt = file.nameWithoutExtension

            val candidateFiles = listOf(
                java.io.File(parent, "$baseWithoutExt.jpg"),
                java.io.File(parent, "$baseWithoutExt.png"),
                java.io.File(parent, "$baseWithoutExt.jpeg"),
                java.io.File(parent, "cover.jpg"),
                java.io.File(parent, "cover.png"),
                java.io.File(parent, "folder.jpg"),
                java.io.File(parent, "album.jpg")
            )
            val matched = candidateFiles.firstOrNull { it.exists() && it.canRead() && it.length() > 0 }
            matched?.toURI()?.toString()
        } catch (_: Exception) {
            null
        }
    }

    fun findMatchingArtworkForUri(uri: Uri): String? {
        // Try MediaStore lookup first
        try {
            val projection = arrayOf(MediaStore.Audio.Media.DATA)
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val data = cursor.getString(0)
                    if (!data.isNullOrBlank()) {
                        val art = findMatchingArtworkForFilePath(data)
                        if (!art.isNullOrBlank()) return art
                    }
                }
            }
        } catch (_: Exception) {}

        // Try path resolution
        try {
            val path = uri.path ?: ""
            val cleanPath = when {
                path.contains("/document/primary:") -> "/storage/emulated/0/" + path.substringAfter("/document/primary:")
                path.startsWith("/raw:") -> path.substringAfter("/raw:")
                path.startsWith("/storage/") -> path
                else -> null
            }
            if (cleanPath != null) {
                val art = findMatchingArtworkForFilePath(cleanPath)
                if (!art.isNullOrBlank()) return art
            }
        } catch (_: Exception) {}

        return null
    }

    data class CompanionLyrics(
        val rawLyrics: String,
        val uriString: String,
        val isLrc: Boolean
    )

    data class AudioImportCandidate(
        val audioUri: Uri,
        val companionLyrics: String?,
        val companionLyricsUri: String?
    )

    data class BatchImportResult(
        val importedTracks: List<Track>,
        val orphanLyricsMap: Map<String, CompanionLyrics> // exact normalized base name -> lyrics content + uri
    )

    data class ParsedImportBatch(
        val audioEntries: List<AudioImportCandidate>,
        val orphanLyricsMap: Map<String, CompanionLyrics>
    )

    suspend fun prepareAudioAndLyricsBatch(uris: List<Uri>): ParsedImportBatch = withContext(Dispatchers.IO) {
        val lyricsMap = mutableMapOf<String, CompanionLyrics>()
        val audioUris = mutableListOf<Uri>()

        for (uri in uris) {
            val fileName = getFileNameFromUri(uri)
            val lower = fileName.lowercase()
            if (lower.endsWith(".lrc") || lower.endsWith(".txt")) {
                val text = lyricsAutoLoader.readLyricsFromUri(uri)
                if (!text.isNullOrBlank()) {
                    lyricsAutoLoader.takePersistableReadPermission(uri)
                    val base = LyricsAutoLoader.extractNormalizedBaseName(fileName)
                    val isLrc = lower.endsWith(".lrc")
                    val existing = lyricsMap[base]
                    // Prioritize .lrc over .txt for the same exact basename
                    if (existing == null || (!existing.isLrc && isLrc)) {
                        lyricsMap[base] = CompanionLyrics(
                            rawLyrics = text,
                            uriString = uri.toString(),
                            isLrc = isLrc
                        )
                    }
                }
            } else {
                audioUris.add(uri)
            }
        }

        val usedLyricsKeys = mutableSetOf<String>()
        val audioEntries = mutableListOf<AudioImportCandidate>()

        for (audioUri in audioUris) {
            val audioName = getFileNameFromUri(audioUri)
            val audioBase = LyricsAutoLoader.extractNormalizedBaseName(audioName)

            // Strict exact normalized basename match only — never fuzzy substring match
            val companion = lyricsMap[audioBase]
            if (companion != null) {
                usedLyricsKeys.add(audioBase)
            }

            audioEntries.add(
                AudioImportCandidate(
                    audioUri = audioUri,
                    companionLyrics = companion?.rawLyrics,
                    companionLyricsUri = companion?.uriString
                )
            )
        }

        val remainingLyrics = lyricsMap.filterKeys { !usedLyricsKeys.contains(it) }
        ParsedImportBatch(audioEntries, remainingLyrics)
    }

    suspend fun importAudioAndLyricsBatch(uris: List<Uri>): BatchImportResult = withContext(Dispatchers.IO) {
        val parsed = prepareAudioAndLyricsBatch(uris)
        val newlyImported = mutableListOf<Track>()

        for (entry in parsed.audioEntries) {
            val track = importAudioFromUri(
                uri = entry.audioUri,
                companionLyrics = entry.companionLyrics,
                companionLyricsUri = entry.companionLyricsUri
            )
            if (track != null) {
                newlyImported.add(track)
            }
        }

        BatchImportResult(newlyImported, parsed.orphanLyricsMap)
    }
}
