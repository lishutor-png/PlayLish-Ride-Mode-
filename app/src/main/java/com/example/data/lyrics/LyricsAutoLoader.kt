package com.example.data.lyrics

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import com.example.data.model.LyricsParser
import com.example.data.storage.TrackStorage
import java.io.File
import java.io.FileNotFoundException
import java.text.Normalizer
import java.util.concurrent.ConcurrentLinkedDeque

/**
 * Resolves and reads `.lrc` lyric files matching an audio file's base filename via:
 * 1) Saved LRC URI (for subsequent playbacks)
 * 2) Direct file-system / MediaStore sibling lookup (case-insensitive exact basename)
 * 3) Persisted SAF folder tree URIs (`ACTION_OPEN_DOCUMENT_TREE`) with health & disambiguation checks
 */
class LyricsAutoLoader(private val context: Context) {

    data class ResolvedLyrics(
        val rawLyrics: String,
        val lyricsUri: String,
        val matchedFileName: String
    )

    enum class FolderAccessState {
        ACTIVE,
        PERMISSION_REVOKED,
        FOLDER_UNAVAILABLE
    }

    data class GrantedFolderHealth(
        val uriString: String,
        val displayName: String,
        val state: FolderAccessState,
        val errorMessage: String? = null
    )

    data class LrcCandidate(
        val documentUri: Uri,
        val displayName: String,
        val normalizedBase: String,
        val relativeFolder: String,
        val relativeFolderFromRoot: String,
        val depth: Int
    )

    data class AudioCandidate(
        val documentUri: Uri,
        val displayName: String,
        val normalizedBase: String,
        val relativeFolder: String,
        val relativeFolderFromRoot: String,
        val depth: Int
    )

    data class FolderScanResult(
        val treeUri: Uri,
        val health: GrantedFolderHealth,
        val audioFiles: List<AudioCandidate>,
        val lrcFiles: List<LrcCandidate>
    )

    sealed class LrcLookupOutcome {
        data class Found(
            val resolved: ResolvedLyrics,
            val lineCount: Int,
            val isSynced: Boolean
        ) : LrcLookupOutcome()

        data class Ambiguous(
            val candidateDisplayNames: List<String>,
            val candidateUris: List<String>
        ) : LrcLookupOutcome()

        data class FolderPermissionIssue(
            val health: GrantedFolderHealth
        ) : LrcLookupOutcome()

        data class ReadFailed(
            val matchedFileName: String,
            val reason: String
        ) : LrcLookupOutcome()

        data class EmptyParsed(
            val matchedFileName: String
        ) : LrcLookupOutcome()

        object NotFound : LrcLookupOutcome()
    }

    fun getRecentDiagnosticsSnapshot(): List<String> = diagnosticLogs.toList()

    fun clearDiagnostics() {
        diagnosticLogs.clear()
    }

    fun recordDiagnostic(event: String, detail: String, isWarning: Boolean = false) {
        val line = "[$event] $detail"
        diagnosticLogs.addLast(line)
        while (diagnosticLogs.size > MAX_DIAGNOSTIC_EVENTS) {
            diagnosticLogs.pollFirst()
        }
        try {
            if (isWarning) {
                Log.w(TAG, line)
            } else {
                Log.d(TAG, line)
            }
        } catch (_: Throwable) {}
    }

    fun getFileNameFromUri(uri: Uri): String {
        var name: String? = null
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        name = cursor.getString(idx)
                    }
                }
            }
        } catch (_: Throwable) {}

        if (!name.isNullOrBlank()) return name!!

        val lastSegment = Uri.decode(uri.lastPathSegment ?: return "")
        val cleaned = lastSegment.substringAfterLast('/')
        return if (cleaned.contains(':')) cleaned.substringAfterLast(':') else cleaned
    }

    fun getTreeFolderDisplayName(treeUri: Uri): String {
        try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            context.contentResolver.query(
                rootDocUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val displayName = if (idx >= 0) cursor.getString(idx) else null
                    if (!displayName.isNullOrBlank()) return displayName
                }
            }
        } catch (_: Throwable) {}

        val decoded = Uri.decode(treeUri.toString())
        val rawName = decoded.substringAfterLast(':').substringAfterLast('/').trim('/')
        return rawName.ifBlank { "Folder Musik" }
    }

    /**
     * Takes persistable read permission for a picked document or tree URI and returns true
     * when the Android ContentResolver confirms it is persisted in `persistedUriPermissions`.
     */
    fun takePersistableReadPermission(uri: Uri): Boolean {
        return try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            val recorded = context.contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission
            }
            recordDiagnostic(
                "PERM_GRANT",
                "uri=$uri persistedInSystem=$recorded"
            )
            recorded
        } catch (se: SecurityException) {
            recordDiagnostic(
                "PERM_GRANT_DENIED",
                "uri=$uri error=${se.message ?: "SecurityException"}",
                isWarning = true
            )
            false
        } catch (t: Throwable) {
            recordDiagnostic(
                "PERM_GRANT_WARN",
                "uri=$uri detail=${t.javaClass.simpleName}",
                isWarning = true
            )
            false
        }
    }

    fun hasPersistedReadPermission(uri: Uri): Boolean {
        return try {
            context.contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun inspectFolderHealth(folder: TrackStorage.PersistedMusicFolder): GrantedFolderHealth {
        val treeUri = runCatching { Uri.parse(folder.uriString) }.getOrNull()
            ?: return GrantedFolderHealth(
                uriString = folder.uriString,
                displayName = folder.displayName,
                state = FolderAccessState.FOLDER_UNAVAILABLE,
                errorMessage = "URI folder \"${folder.displayName}\" tidak valid."
            )

        val resolver = context.contentResolver
        val hasPersisted = hasPersistedReadPermission(treeUri)
        if (folder.persistedViaFramework && !hasPersisted) {
            val msg = "Izin akses folder \"${folder.displayName}\" telah dicabut. Pilih kembali folder musik agar lirik .LRC dapat dimuat otomatis."
            recordDiagnostic("FOLDER_REVOKED", "treeUri=$treeUri displayName=${folder.displayName}", isWarning = true)
            return GrantedFolderHealth(
                uriString = folder.uriString,
                displayName = folder.displayName,
                state = FolderAccessState.PERMISSION_REVOKED,
                errorMessage = msg
            )
        }

        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Throwable) {
            try {
                DocumentsContract.getDocumentId(treeUri)
            } catch (_: Throwable) {
                null
            }
        }
        if (rootDocId.isNullOrBlank()) {
            val msg = "Folder \"${folder.displayName}\" tidak lagi tersedia."
            recordDiagnostic("FOLDER_UNAVAILABLE", "treeUri=$treeUri reason=no_root_doc_id", isWarning = true)
            return GrantedFolderHealth(
                uriString = folder.uriString,
                displayName = folder.displayName,
                state = FolderAccessState.FOLDER_UNAVAILABLE,
                errorMessage = msg
            )
        }

        val childrenUri = try {
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)
        } catch (_: Throwable) {
            null
        } ?: return GrantedFolderHealth(
            uriString = folder.uriString,
            displayName = folder.displayName,
            state = FolderAccessState.FOLDER_UNAVAILABLE,
            errorMessage = "Folder \"${folder.displayName}\" tidak dapat dibuka."
        )

        return try {
            val cursor = resolver.query(
                childrenUri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null
            )
            if (cursor == null) {
                val msg = "Folder \"${folder.displayName}\" tidak tersedia atau telah dihapus."
                recordDiagnostic("FOLDER_UNAVAILABLE", "treeUri=$treeUri reason=null_cursor", isWarning = true)
                GrantedFolderHealth(
                    uriString = folder.uriString,
                    displayName = folder.displayName,
                    state = FolderAccessState.FOLDER_UNAVAILABLE,
                    errorMessage = msg
                )
            } else {
                cursor.use { }
                GrantedFolderHealth(
                    uriString = folder.uriString,
                    displayName = folder.displayName,
                    state = FolderAccessState.ACTIVE
                )
            }
        } catch (se: SecurityException) {
            val msg = "Izin akses folder \"${folder.displayName}\" dicabut oleh sistem. Pilih ulang folder musik."
            recordDiagnostic("FOLDER_REVOKED", "treeUri=$treeUri exception=${se.message}", isWarning = true)
            GrantedFolderHealth(
                uriString = folder.uriString,
                displayName = folder.displayName,
                state = FolderAccessState.PERMISSION_REVOKED,
                errorMessage = msg
            )
        } catch (fnf: FileNotFoundException) {
            val msg = "Folder \"${folder.displayName}\" tidak ditemukan atau sudah dipindahkan."
            recordDiagnostic("FOLDER_UNAVAILABLE", "treeUri=$treeUri exception=${fnf.message}", isWarning = true)
            GrantedFolderHealth(
                uriString = folder.uriString,
                displayName = folder.displayName,
                state = FolderAccessState.FOLDER_UNAVAILABLE,
                errorMessage = msg
            )
        } catch (t: Throwable) {
            val msg = "Folder \"${folder.displayName}\" tidak dapat diakses (${t.javaClass.simpleName})."
            recordDiagnostic("FOLDER_UNAVAILABLE", "treeUri=$treeUri exception=${t.javaClass.simpleName}", isWarning = true)
            GrantedFolderHealth(
                uriString = folder.uriString,
                displayName = folder.displayName,
                state = FolderAccessState.FOLDER_UNAVAILABLE,
                errorMessage = msg
            )
        }
    }

    fun readLyricsFromUri(uri: Uri): String? {
        return try {
            val raw = when (uri.scheme?.lowercase()) {
                "file" -> {
                    val path = uri.path ?: return null
                    val file = File(path)
                    if (!file.exists() || !file.isFile || !file.canRead() || file.length() == 0L) {
                        return null
                    }
                    file.readText(Charsets.UTF_8)
                }
                else -> {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    }
                }
            }
            val cleaned = sanitizeLyricsText(raw)
            if (cleaned.isNullOrBlank()) {
                recordDiagnostic(
                    "LRC_READ_FAIL",
                    "lrcUri=$uri reason=empty_content",
                    isWarning = true
                )
                return null
            }
            val parsed = LyricsParser.parse(cleaned)
            recordDiagnostic(
                "LRC_READ_SUCCESS",
                "lrcUri=$uri bytes=${cleaned.toByteArray(Charsets.UTF_8).size}"
            )
            recordDiagnostic(
                "LRC_PARSED",
                "lrcUri=$uri parsedLines=${parsed.size} synced=${LyricsParser.isSynced(parsed)}",
                isWarning = parsed.isEmpty()
            )
            cleaned
        } catch (se: SecurityException) {
            recordDiagnostic(
                "LRC_READ_FAIL",
                "lrcUri=$uri error=SecurityException",
                isWarning = true
            )
            null
        } catch (t: Throwable) {
            recordDiagnostic(
                "LRC_READ_FAIL",
                "lrcUri=$uri error=${t.javaClass.simpleName}",
                isWarning = true
            )
            null
        }
    }

    fun findMatchingLrcForFilePath(filePath: String): ResolvedLyrics? {
        if (filePath.isBlank()) return null
        return try {
            val audioFile = File(filePath)
            val parent = audioFile.parentFile ?: return null
            if (!parent.exists() || !parent.isDirectory) return null
            val targetBase = extractNormalizedBaseName(audioFile.name)
            if (targetBase.isBlank()) return null

            val children = parent.listFiles() ?: return null
            val matches = children
                .filter { it.isFile && it.canRead() && it.length() > 0L && isLrcFileName(it.name) }
                .filter { extractNormalizedBaseName(it.name) == targetBase }
                .sortedBy { it.name.lowercase() }

            if (matches.isEmpty()) return null
            if (matches.size > 1) {
                recordDiagnostic(
                    "LRC_PATH_AMBIGUOUS",
                    "audioPath=$filePath candidates=${matches.map { it.name }}",
                    isWarning = true
                )
                return null
            }

            val matchedFile = matches.first()
            val text = sanitizeLyricsText(matchedFile.readText(Charsets.UTF_8)) ?: return null
            val parsed = LyricsParser.parse(text)
            if (parsed.isEmpty()) {
                recordDiagnostic(
                    "LRC_EMPTY_PARSED",
                    "audioFile=${audioFile.name} lrcFile=${matchedFile.name} parsedLines=0",
                    isWarning = true
                )
                return null
            }
            val resolved = ResolvedLyrics(
                rawLyrics = text,
                lyricsUri = matchedFile.toURI().toString(),
                matchedFileName = matchedFile.name
            )
            recordDiagnostic(
                "LRC_PATH_MATCH",
                "audioFile=${audioFile.name} lrcUri=${resolved.lyricsUri} lines=${parsed.size}"
            )
            resolved
        } catch (_: Throwable) {
            null
        }
    }

    fun findMatchingLrcForAudioUri(
        audioUri: Uri,
        knownFileName: String? = null,
        persistedTreeUris: List<Uri> = emptyList(),
        persistedFolders: List<TrackStorage.PersistedMusicFolder> = emptyList(),
        preferredRelativePath: String? = null
    ): ResolvedLyrics? {
        return when (
            val outcome = findMatchingLrcForAudioUriDetailed(
                audioUri = audioUri,
                knownFileName = knownFileName,
                persistedTreeUris = persistedTreeUris,
                persistedFolders = persistedFolders,
                preferredRelativePath = preferredRelativePath
            )
        ) {
            is LrcLookupOutcome.Found -> outcome.resolved
            else -> null
        }
    }

    fun findMatchingLrcForAudioUriDetailed(
        audioUri: Uri,
        knownFileName: String? = null,
        persistedTreeUris: List<Uri> = emptyList(),
        persistedFolders: List<TrackStorage.PersistedMusicFolder> = emptyList(),
        preferredRelativePath: String? = null
    ): LrcLookupOutcome {
        val resolver = context.contentResolver
        recordDiagnostic("AUDIO_URI_RECEIVED", "audioUri=$audioUri")
        val audioFileName = knownFileName?.takeIf { it.isNotBlank() } ?: getFileNameFromUri(audioUri)
        val targetBase = extractNormalizedBaseName(audioFileName)
        recordDiagnostic(
            "AUDIO_FILENAME",
            "fileName='$audioFileName' base='$targetBase'",
            isWarning = targetBase.isBlank()
        )
        if (targetBase.isBlank()) {
            recordDiagnostic("LRC_SEARCH_SKIP", "audioUri=$audioUri reason=blank_basename", isWarning = true)
            return LrcLookupOutcome.NotFound
        }

        // Inspect granted folders so revoked permissions are logged & reported accurately
        val folderHealthList = persistedFolders.map { inspectFolderHealth(it) }
        val activeFolderUris = if (persistedFolders.isNotEmpty()) {
            folderHealthList
                .filter { it.state == FolderAccessState.ACTIVE }
                .mapNotNull { runCatching { Uri.parse(it.uriString) }.getOrNull() }
        } else {
            persistedTreeUris
        }
        val combinedTrees = buildCombinedTreeUriList(resolver, activeFolderUris, folderHealthList)

        recordDiagnostic(
            "FOLDER_PERM_CHECK",
            "folderPermAvailable=${combinedTrees.isNotEmpty()} activeCount=${combinedTrees.size} revokedCount=${folderHealthList.count { it.state != FolderAccessState.ACTIVE }}",
            isWarning = combinedTrees.isEmpty() && folderHealthList.any { it.state != FolderAccessState.ACTIVE }
        )
        recordDiagnostic(
            "LRC_SEARCH_START",
            "audioUri=$audioUri base='$targetBase' activeFolders=$combinedTrees"
        )

        // 1. Try MediaStore.Audio.Media.DATA -> direct sibling scan (legacy / same-owner storage)
        try {
            resolver.query(
                audioUri,
                arrayOf(MediaStore.Audio.Media.DATA),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val dataPath = cursor.getString(0)
                    if (!dataPath.isNullOrBlank()) {
                        findMatchingLrcForFilePath(dataPath)?.let { resolved ->
                            val parsed = LyricsParser.parse(resolved.rawLyrics)
                            return LrcLookupOutcome.Found(resolved, parsed.size, LyricsParser.isSynced(parsed))
                        }
                    }
                }
            }
        } catch (_: Throwable) {}

        // 2. Try file:// or well-known storage path mapping
        extractDirectFilePathFromUri(audioUri)?.let { directPath ->
            findMatchingLrcForFilePath(directPath)?.let { resolved ->
                val parsed = LyricsParser.parse(resolved.rawLyrics)
                return LrcLookupOutcome.Found(resolved, parsed.size, LyricsParser.isSynced(parsed))
            }
        }

        // 3. Try SAF Folder Tree URIs (ACTION_OPEN_DOCUMENT_TREE)
        val preferredSubPath = preferredRelativePath?.trim('/')?.takeIf { it.isNotEmpty() }
            ?: extractRelativeFolderHint(audioUri)
        if (combinedTrees.isNotEmpty()) {
            val treeOutcome = findMatchingLrcInTreeUrisDetailed(
                resolver = resolver,
                targetBase = targetBase,
                treeUris = combinedTrees,
                preferredSubPath = preferredSubPath
            )
            if (treeOutcome !is LrcLookupOutcome.NotFound) {
                return treeOutcome
            }
        }

        // 4. Report folder permission issue if saved folders were revoked or deleted
        val brokenFolder = folderHealthList.firstOrNull { it.state != FolderAccessState.ACTIVE }
        if (brokenFolder != null) {
            return LrcLookupOutcome.FolderPermissionIssue(brokenFolder)
        }

        // 5. Fallback MediaStore.Files query (only when strictly 1 non-ambiguous exact match)
        queryMediaStoreFilesForLrc(resolver, targetBase)?.let { resolved ->
            val parsed = LyricsParser.parse(resolved.rawLyrics)
            return LrcLookupOutcome.Found(resolved, parsed.size, LyricsParser.isSynced(parsed))
        }

        recordDiagnostic("LRC_NOT_FOUND", "audioUri=$audioUri base='$targetBase'")
        return LrcLookupOutcome.NotFound
    }

    fun findMatchingLrcInTreeUris(
        targetBase: String,
        treeUris: List<Uri>,
        preferredSubPath: String? = null
    ): ResolvedLyrics? {
        if (targetBase.isBlank()) return null
        val resolver = context.contentResolver
        val combined = buildCombinedTreeUriList(resolver, treeUris, emptyList())
        return when (
            val outcome = findMatchingLrcInTreeUrisDetailed(
                resolver = resolver,
                targetBase = targetBase,
                treeUris = combined,
                preferredSubPath = preferredSubPath
            )
        ) {
            is LrcLookupOutcome.Found -> outcome.resolved
            else -> null
        }
    }

    fun findMatchingLrcInTreeUrisDetailed(
        resolver: ContentResolver = context.contentResolver,
        targetBase: String,
        treeUris: List<Uri>,
        preferredSubPath: String? = null
    ): LrcLookupOutcome {
        if (targetBase.isBlank() || treeUris.isEmpty()) return LrcLookupOutcome.NotFound

        val allExactCandidates = mutableListOf<LrcCandidate>()
        for (treeUri in treeUris) {
            val lrcEntries = collectLrcEntriesFromTree(resolver, treeUri)
            allExactCandidates.addAll(lrcEntries.filter { it.normalizedBase == targetBase })
        }

        // Deduplicate by document URI and by canonical path+name across overlapping trees
        val uniqueCandidates = allExactCandidates
            .distinctBy { it.documentUri.toString() }
            .distinctBy { "${it.relativeFolderFromRoot.lowercase()}/${it.displayName.lowercase()}" }

        recordDiagnostic(
            "LRC_CANDIDATES",
            "base='$targetBase' count=${uniqueCandidates.size} candidates=${uniqueCandidates.map { "${it.relativeFolderFromRoot}/${it.displayName}" }}"
        )

        if (uniqueCandidates.isEmpty()) return LrcLookupOutcome.NotFound

        val selectedCandidate: LrcCandidate? = when {
            uniqueCandidates.size == 1 -> uniqueCandidates.first()
            !preferredSubPath.isNullOrBlank() -> {
                val siblingMatches = uniqueCandidates.filter { candidate ->
                    matchesFolderHint(candidate, preferredSubPath)
                }
                when (siblingMatches.size) {
                    1 -> siblingMatches.first()
                    else -> null
                }
            }
            else -> null
        }

        if (selectedCandidate == null) {
            recordDiagnostic(
                "LRC_AMBIGUOUS",
                "base='$targetBase' ambiguousCount=${uniqueCandidates.size} uris=${uniqueCandidates.map { it.documentUri }}",
                isWarning = true
            )
            return LrcLookupOutcome.Ambiguous(
                candidateDisplayNames = uniqueCandidates.map {
                    if (it.relativeFolderFromRoot.isBlank()) it.displayName
                    else "${it.relativeFolderFromRoot}/${it.displayName}"
                },
                candidateUris = uniqueCandidates.map { it.documentUri.toString() }
            )
        }

        recordDiagnostic(
            "LRC_FOUND",
            "base='$targetBase' lrcFile='${selectedCandidate.displayName}' lrcUri=${selectedCandidate.documentUri}"
        )
        val text = readLyricsFromUri(selectedCandidate.documentUri)
        if (text == null) {
            return LrcLookupOutcome.ReadFailed(
                matchedFileName = selectedCandidate.displayName,
                reason = "File lirik \"${selectedCandidate.displayName}\" ditemukan tetapi gagal dibaca."
            )
        }
        takePersistableReadPermission(selectedCandidate.documentUri)
        val parsed = LyricsParser.parse(text)
        if (parsed.isEmpty()) {
            recordDiagnostic(
                "LRC_EMPTY_PARSED",
                "base='$targetBase' lrcFile='${selectedCandidate.displayName}' parsedLines=0",
                isWarning = true
            )
            return LrcLookupOutcome.EmptyParsed(selectedCandidate.displayName)
        }
        val resolved = ResolvedLyrics(
            rawLyrics = text,
            lyricsUri = selectedCandidate.documentUri.toString(),
            matchedFileName = selectedCandidate.displayName
        )
        recordDiagnostic(
            "LRC_MATCHED",
            "base='$targetBase' lrcUri=${resolved.lyricsUri} lines=${parsed.size} synced=${LyricsParser.isSynced(parsed)}"
        )
        return LrcLookupOutcome.Found(resolved, parsed.size, LyricsParser.isSynced(parsed))
    }

    /**
     * Scans a granted SAF folder tree for BOTH audio files and `.lrc` lyric files,
     * reporting permission or folder availability failures accurately.
     */
    fun scanFolderTree(
        folder: TrackStorage.PersistedMusicFolder
    ): FolderScanResult {
        val health = inspectFolderHealth(folder)
        val treeUri = runCatching { Uri.parse(folder.uriString) }.getOrNull()
            ?: return FolderScanResult(
                treeUri = Uri.EMPTY,
                health = health,
                audioFiles = emptyList(),
                lrcFiles = emptyList()
            )

        if (health.state != FolderAccessState.ACTIVE) {
            return FolderScanResult(
                treeUri = treeUri,
                health = health,
                audioFiles = emptyList(),
                lrcFiles = emptyList()
            )
        }

        val (audio, lrc) = collectEntriesFromTree(context.contentResolver, treeUri)
        recordDiagnostic(
            "FOLDER_SCAN",
            "treeUri=$treeUri audioCount=${audio.size} lrcCount=${lrc.size}"
        )
        return FolderScanResult(
            treeUri = treeUri,
            health = health,
            audioFiles = audio,
            lrcFiles = lrc
        )
    }

    fun indexLrcFilesInTrees(treeUris: List<Uri>): Map<String, List<LrcCandidate>> {
        val resolver = context.contentResolver
        val combined = buildCombinedTreeUriList(resolver, treeUris, emptyList())
        val map = LinkedHashMap<String, MutableList<LrcCandidate>>()
        for (treeUri in combined) {
            for (entry in collectLrcEntriesFromTree(resolver, treeUri)) {
                val list = map.getOrPut(entry.normalizedBase) { mutableListOf() }
                val dup = list.any {
                    it.documentUri == entry.documentUri ||
                        (it.relativeFolderFromRoot.equals(entry.relativeFolderFromRoot, ignoreCase = true) &&
                            it.displayName.equals(entry.displayName, ignoreCase = true))
                }
                if (!dup) {
                    list.add(entry)
                }
            }
        }
        return map
    }

    private fun collectLrcEntriesFromTree(
        resolver: ContentResolver,
        treeUri: Uri
    ): List<LrcCandidate> = collectEntriesFromTree(resolver, treeUri).second

    private fun collectEntriesFromTree(
        resolver: ContentResolver,
        treeUri: Uri
    ): Pair<List<AudioCandidate>, List<LrcCandidate>> {
        val audioResults = mutableListOf<AudioCandidate>()
        val lrcResults = mutableListOf<LrcCandidate>()
        val visitedDocs = HashSet<String>()
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Throwable) {
            try {
                DocumentsContract.getDocumentId(treeUri)
            } catch (_: Throwable) {
                null
            }
        } ?: return emptyList<AudioCandidate>() to emptyList()

        val rootFolderPrefix = extractFolderPrefixFromDocId(rootDocId)

        val queue = ArrayDeque<Triple<String, String, Int>>() // (docId, relFolder, depth)
        queue.add(Triple(rootDocId, "", 0))

        var scannedCount = 0
        val maxScannedEntries = 10_000
        val maxDepth = 8

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        while (queue.isNotEmpty() && scannedCount < maxScannedEntries) {
            val (currentDocId, relFolder, depth) = queue.removeFirst()
            if (!visitedDocs.add(currentDocId)) continue

            val childrenUri = try {
                DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)
            } catch (_: Throwable) {
                null
            } ?: continue

            try {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

                    while (cursor.moveToNext() && scannedCount < maxScannedEntries) {
                        scannedCount++
                        val docId = if (idCol >= 0) cursor.getString(idCol) else null
                        val displayName = if (nameCol >= 0) cursor.getString(nameCol) else null
                        val mimeType = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                        if (docId.isNullOrBlank() || displayName.isNullOrBlank()) continue

                        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < maxDepth) {
                                val nextFolder = if (relFolder.isEmpty()) displayName else "$relFolder/$displayName"
                                queue.add(Triple(docId, nextFolder, depth + 1))
                            }
                        } else {
                            val fullRel = when {
                                rootFolderPrefix.isEmpty() -> relFolder
                                relFolder.isEmpty() -> rootFolderPrefix
                                else -> "$rootFolderPrefix/$relFolder"
                            }
                            if (isLrcFileName(displayName)) {
                                val normBase = extractNormalizedBaseName(displayName)
                                if (normBase.isNotBlank()) {
                                    val docUri = runCatching {
                                        DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                    }.getOrNull()
                                    if (docUri != null) {
                                        lrcResults.add(
                                            LrcCandidate(
                                                documentUri = docUri,
                                                displayName = displayName,
                                                normalizedBase = normBase,
                                                relativeFolder = relFolder,
                                                relativeFolderFromRoot = fullRel,
                                                depth = depth
                                            )
                                        )
                                    }
                                }
                            } else if (isSupportedAudioFile(displayName, mimeType)) {
                                val normBase = extractNormalizedBaseName(displayName)
                                if (normBase.isNotBlank()) {
                                    val docUri = runCatching {
                                        DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                    }.getOrNull()
                                    if (docUri != null) {
                                        audioResults.add(
                                            AudioCandidate(
                                                documentUri = docUri,
                                                displayName = displayName,
                                                normalizedBase = normBase,
                                                relativeFolder = relFolder,
                                                relativeFolderFromRoot = fullRel,
                                                depth = depth
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (se: SecurityException) {
                recordDiagnostic("TREE_QUERY_DENIED", "treeUri=$treeUri docId=$currentDocId", isWarning = true)
            } catch (_: Throwable) {}
        }

        return audioResults to lrcResults
    }

    private fun queryMediaStoreFilesForLrc(
        resolver: ContentResolver,
        targetBase: String
    ): ResolvedLyrics? {
        return try {
            val filesUri = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME
            )
            val selection = "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?"
            val exactMatches = mutableListOf<Pair<Uri, String>>()
            resolver.query(filesUri, projection, selection, arrayOf("%.lrc"), null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val name = if (nameCol >= 0) cursor.getString(nameCol) else continue
                    if (!name.isNullOrBlank() && isLrcFileName(name) && extractNormalizedBaseName(name) == targetBase) {
                        val id = if (idCol >= 0) cursor.getLong(idCol) else continue
                        exactMatches.add(Uri.withAppendedPath(filesUri, id.toString()) to name)
                    }
                }
            }
            if (exactMatches.size != 1) {
                if (exactMatches.size > 1) {
                    recordDiagnostic("MEDIASTORE_LRC_AMBIGUOUS", "base='$targetBase' count=${exactMatches.size}", isWarning = true)
                }
                return null
            }
            val (contentUri, name) = exactMatches.first()
            val text = readLyricsFromUri(contentUri)
            if (!text.isNullOrBlank()) {
                ResolvedLyrics(
                    rawLyrics = text,
                    lyricsUri = contentUri.toString(),
                    matchedFileName = name
                )
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun buildCombinedTreeUriList(
        resolver: ContentResolver,
        explicitTrees: List<Uri>,
        healthList: List<GrantedFolderHealth>
    ): List<Uri> {
        val revokedSet = healthList
            .filter { it.state != FolderAccessState.ACTIVE }
            .map { it.uriString }
            .toSet()

        val persistedSystemTrees = try {
            resolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri }
                .filter { uri ->
                    uri.toString() !in revokedSet && try {
                        DocumentsContract.isTreeUri(uri)
                    } catch (_: Throwable) {
                        uri.toString().contains("/tree/")
                    }
                }
        } catch (_: Throwable) {
            emptyList()
        }
        return (explicitTrees + persistedSystemTrees)
            .filter { it.toString() !in revokedSet }
            .distinctBy { it.toString() }
    }

    private fun extractDirectFilePathFromUri(uri: Uri): String? {
        if (uri.scheme.equals("file", ignoreCase = true)) {
            return uri.path
        }
        val path = uri.path ?: return null
        return when {
            path.contains("/document/primary:") -> {
                "/storage/emulated/0/" + path.substringAfter("/document/primary:")
            }
            path.startsWith("/raw:") -> path.substringAfter("/raw:")
            path.startsWith("/storage/") -> path
            else -> null
        }
    }

    private fun extractFolderPrefixFromDocId(rootDocId: String): String {
        val afterColon = when {
            rootDocId.contains(':') -> rootDocId.substringAfter(':')
            rootDocId == "root" -> ""
            rootDocId.startsWith("root/") -> rootDocId.removePrefix("root/")
            else -> rootDocId
        }
        return afterColon.trim('/')
    }

    fun extractRelativeFolderHint(uri: Uri): String? {
        val decoded = Uri.decode(uri.toString())
        return when {
            decoded.contains("/document/") -> {
                val docPart = decoded.substringAfterLast("/document/")
                when {
                    docPart.contains(':') -> {
                        val clean = docPart.substringAfter(':')
                        when {
                            clean.contains('/') -> clean.substringBeforeLast('/').trim('/')
                            docPart.startsWith("primary:", ignoreCase = true) -> ""
                            else -> null // Ignore opaque media provider IDs like "audio:1234"
                        }
                    }
                    docPart.startsWith("root/") -> {
                        val rel = docPart.removePrefix("root/")
                        if (rel.contains('/')) rel.substringBeforeLast('/').trim('/') else ""
                    }
                    docPart.contains('/') -> docPart.substringBeforeLast('/').trim('/')
                    else -> null
                }
            }
            decoded.contains("primary:") -> {
                val afterPrimary = decoded.substringAfterLast("primary:")
                if (afterPrimary.contains('/')) afterPrimary.substringBeforeLast('/').trim('/') else ""
            }
            else -> null
        }
    }

    fun matchesFolderHint(candidate: LrcCandidate, preferredHint: String): Boolean {
        val hint = preferredHint.trim('/')
        if (hint.isEmpty()) {
            return candidate.relativeFolder.isEmpty() || candidate.relativeFolderFromRoot.isEmpty()
        }
        return candidate.relativeFolderFromRoot.equals(hint, ignoreCase = true) ||
            candidate.relativeFolder.equals(hint, ignoreCase = true)
    }

    companion object {
        private const val TAG = "PlayLishLrcLoader"
        private const val MAX_DIAGNOSTIC_EVENTS = 80
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "flac", "wav", "alac", "aac", "ogg", "opus", "m4a", "aiff", "dsf", "wma"
        )
        private val diagnosticLogs = ConcurrentLinkedDeque<String>()

        fun isLrcFileName(fileName: String): Boolean {
            return fileName.trim().lowercase().endsWith(".lrc")
        }

        fun isSupportedAudioFile(fileName: String, mimeType: String?): Boolean {
            val ext = fileName.trim().substringAfterLast('.', "").lowercase()
            if (ext in AUDIO_EXTENSIONS) return true
            if (mimeType != null && mimeType.startsWith("audio/", ignoreCase = true)) {
                return ext != "lrc" && ext != "txt"
            }
            return false
        }

        /**
         * Normalizes an audio or lyric filename into a strict matching key:
         * - Takes only the filename component (strips path prefixes)
         * - Strips only the final extension (preserving dots in names like `Dr.Dre`)
         * - Unicode NFC normalizes, removes zero-width chars/NBSP, trims, and lowercases
         * - Preserves special characters & word boundaries (never strips words or does fuzzy matching)
         */
        fun extractNormalizedBaseName(fileNameOrPath: String): String {
            if (fileNameOrPath.isBlank()) return ""
            val fileOnly = fileNameOrPath
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .substringAfterLast(':')
            val withoutExt = if (fileOnly.contains('.')) {
                val candidate = fileOnly.substringBeforeLast('.')
                if (candidate.isNotEmpty()) candidate else fileOnly
            } else {
                fileOnly
            }
            val cleaned = withoutExt
                .replace('\u00A0', ' ')
                .replace("\u200B", "")
                .replace("\uFEFF", "")
                .trim()
                .replace(WHITESPACE_REGEX, " ")
            return Normalizer.normalize(cleaned, Normalizer.Form.NFC).lowercase()
        }

        fun sanitizeLyricsText(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val stripped = raw.removePrefix("\uFEFF").trim()
            return stripped.takeIf { it.isNotBlank() }
        }
    }
}
