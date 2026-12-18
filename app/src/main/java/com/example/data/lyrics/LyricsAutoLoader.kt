package com.example.data.lyrics

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.text.Normalizer

/**
 * Resolves and reads `.lrc` lyric files matching an audio file's base filename via:
 * 1) Saved LRC URI (for subsequent playbacks)
 * 2) Direct file-system / MediaStore sibling lookup (case-insensitive exact basename)
 * 3) Persisted SAF folder tree URIs (`ACTION_OPEN_DOCUMENT_TREE`)
 */
class LyricsAutoLoader(private val context: Context) {

    data class ResolvedLyrics(
        val rawLyrics: String,
        val lyricsUri: String,
        val matchedFileName: String
    )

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

        val lastSegment = uri.lastPathSegment ?: return ""
        val cleaned = lastSegment.substringAfterLast('/')
        return if (cleaned.contains(':')) cleaned.substringAfterLast(':') else cleaned
    }

    fun takePersistableReadPermission(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Throwable) {}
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
            sanitizeLyricsText(raw)
        } catch (_: Throwable) {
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
            val matchedFile = children
                .filter { it.isFile && it.canRead() && it.length() > 0L && isLrcFileName(it.name) }
                .sortedBy { it.name.lowercase() }
                .firstOrNull { candidate ->
                    extractNormalizedBaseName(candidate.name) == targetBase
                } ?: return null

            val text = sanitizeLyricsText(matchedFile.readText(Charsets.UTF_8)) ?: return null
            ResolvedLyrics(
                rawLyrics = text,
                lyricsUri = matchedFile.toURI().toString(),
                matchedFileName = matchedFile.name
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun findMatchingLrcForAudioUri(
        audioUri: Uri,
        knownFileName: String? = null,
        persistedTreeUris: List<Uri> = emptyList()
    ): ResolvedLyrics? {
        val resolver = context.contentResolver
        val audioFileName = knownFileName?.takeIf { it.isNotBlank() } ?: getFileNameFromUri(audioUri)
        val targetBase = extractNormalizedBaseName(audioFileName)
        if (targetBase.isBlank()) return null

        // 1. Try MediaStore.Audio.Media.DATA -> sibling folder scan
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
                        findMatchingLrcForFilePath(dataPath)?.let { return it }
                    }
                }
            }
        } catch (_: Throwable) {}

        // 2. Try file:// or well-known storage path mapping
        extractDirectFilePathFromUri(audioUri)?.let { directPath ->
            findMatchingLrcForFilePath(directPath)?.let { return it }
        }

        // 3. Try SAF Document Provider parent or persisted SAF Folder Tree URIs
        val allTrees = buildCombinedTreeUriList(resolver, persistedTreeUris)
        val preferredSubPath = extractRelativeFolderHint(audioUri)
        if (allTrees.isNotEmpty()) {
            findMatchingLrcInTreeUris(
                resolver = resolver,
                targetBase = targetBase,
                treeUris = allTrees,
                preferredSubPath = preferredSubPath
            )?.let { return it }
        }

        // 4. Try MediaStore.Files query if readable on this Android version
        queryMediaStoreFilesForLrc(resolver, targetBase)?.let { return it }

        return null
    }

    fun findMatchingLrcInTreeUris(
        targetBase: String,
        treeUris: List<Uri>,
        preferredSubPath: String? = null
    ): ResolvedLyrics? {
        if (targetBase.isBlank()) return null
        val resolver = context.contentResolver
        val combined = buildCombinedTreeUriList(resolver, treeUris)
        return findMatchingLrcInTreeUris(
            resolver = resolver,
            targetBase = targetBase,
            treeUris = combined,
            preferredSubPath = preferredSubPath
        )
    }

    private fun findMatchingLrcInTreeUris(
        resolver: ContentResolver,
        targetBase: String,
        treeUris: List<Uri>,
        preferredSubPath: String?
    ): ResolvedLyrics? {
        var secondaryMatch: ResolvedLyrics? = null

        for (treeUri in treeUris) {
            val lrcEntries = collectLrcEntriesFromTree(resolver, treeUri)
            if (lrcEntries.isEmpty()) continue

            // Filter by STRICT exact normalized basename (no fuzzy/substring matching)
            val exactCandidates = lrcEntries.filter { it.normalizedBase == targetBase }
            if (exactCandidates.isEmpty()) continue

            // Prioritize match whose relative path matches the audio's folder hint, then shallower depth
            val prioritized = if (!preferredSubPath.isNullOrBlank()) {
                exactCandidates.firstOrNull { candidate ->
                    candidate.relativeFolder.equals(preferredSubPath, ignoreCase = true) ||
                        preferredSubPath.endsWith("/${candidate.relativeFolder}", ignoreCase = true) ||
                        candidate.relativeFolder.endsWith("/$preferredSubPath", ignoreCase = true)
                }
            } else {
                null
            } ?: exactCandidates.minByOrNull { it.depth } ?: continue

            val text = readLyricsFromUri(prioritized.documentUri)
            if (!text.isNullOrBlank()) {
                takePersistableReadPermission(prioritized.documentUri)
                val resolved = ResolvedLyrics(
                    rawLyrics = text,
                    lyricsUri = prioritized.documentUri.toString(),
                    matchedFileName = prioritized.displayName
                )
                if (!preferredSubPath.isNullOrBlank() &&
                    prioritized.relativeFolder.equals(preferredSubPath, ignoreCase = true)
                ) {
                    return resolved
                }
                if (secondaryMatch == null) {
                    secondaryMatch = resolved
                }
            }
        }
        return secondaryMatch
    }

    /**
     * Collects accessible `.lrc` document entries inside a granted SAF tree URI.
     * Supports standard `DocumentsContract` child queries safely and bounds traversal depth/count.
     */
    fun indexLrcFilesInTrees(treeUris: List<Uri>): Map<String, List<LrcCandidate>> {
        val resolver = context.contentResolver
        val combined = buildCombinedTreeUriList(resolver, treeUris)
        val map = LinkedHashMap<String, MutableList<LrcCandidate>>()
        for (treeUri in combined) {
            for (entry in collectLrcEntriesFromTree(resolver, treeUri)) {
                map.getOrPut(entry.normalizedBase) { mutableListOf() }.add(entry)
            }
        }
        return map
    }

    data class LrcCandidate(
        val documentUri: Uri,
        val displayName: String,
        val normalizedBase: String,
        val relativeFolder: String,
        val depth: Int
    )

    private fun collectLrcEntriesFromTree(
        resolver: ContentResolver,
        treeUri: Uri
    ): List<LrcCandidate> {
        val results = mutableListOf<LrcCandidate>()
        val visitedDocs = HashSet<String>()
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Throwable) {
            try {
                DocumentsContract.getDocumentId(treeUri)
            } catch (_: Throwable) {
                null
            }
        } ?: return emptyList()

        val queue = ArrayDeque<Triple<String, String, Int>>() // (docId, relFolder, depth)
        queue.add(Triple(rootDocId, "", 0))

        var scannedCount = 0
        val maxScannedEntries = 800
        val maxDepth = 4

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
                        } else if (isLrcFileName(displayName)) {
                            val normBase = extractNormalizedBaseName(displayName)
                            if (normBase.isNotBlank()) {
                                val docUri = try {
                                    DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                } catch (_: Throwable) {
                                    null
                                }
                                if (docUri != null) {
                                    results.add(
                                        LrcCandidate(
                                            documentUri = docUri,
                                            displayName = displayName,
                                            normalizedBase = normBase,
                                            relativeFolder = relFolder,
                                            depth = depth
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (_: Throwable) {}
        }

        return results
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
            resolver.query(filesUri, projection, selection, arrayOf("%.lrc"), null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val name = if (nameCol >= 0) cursor.getString(nameCol) else continue
                    if (!name.isNullOrBlank() && isLrcFileName(name) && extractNormalizedBaseName(name) == targetBase) {
                        val id = if (idCol >= 0) cursor.getLong(idCol) else continue
                        val contentUri = Uri.withAppendedPath(filesUri, id.toString())
                        val text = readLyricsFromUri(contentUri)
                        if (!text.isNullOrBlank()) {
                            return ResolvedLyrics(
                                rawLyrics = text,
                                lyricsUri = contentUri.toString(),
                                matchedFileName = name
                            )
                        }
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun buildCombinedTreeUriList(
        resolver: ContentResolver,
        explicitTrees: List<Uri>
    ): List<Uri> {
        val persistedSystemTrees = try {
            resolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri }
                .filter { uri ->
                    try {
                        DocumentsContract.isTreeUri(uri)
                    } catch (_: Throwable) {
                        uri.toString().contains("/tree/")
                    }
                }
        } catch (_: Throwable) {
            emptyList()
        }
        return (explicitTrees + persistedSystemTrees).distinctBy { it.toString() }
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

    fun extractRelativeFolderHint(uri: Uri): String? {
        val decoded = Uri.decode(uri.toString())
        return when {
            decoded.contains("primary:") -> {
                val afterPrimary = decoded.substringAfterLast("primary:")
                if (afterPrimary.contains('/')) afterPrimary.substringBeforeLast('/').trim('/') else ""
            }
            decoded.contains("/document/") -> {
                val docPart = decoded.substringAfterLast("/document/")
                val clean = if (docPart.contains(':')) docPart.substringAfter(':') else docPart
                if (clean.contains('/')) clean.substringBeforeLast('/').trim('/') else ""
            }
            else -> null
        }
    }

    companion object {
        private val WHITESPACE_REGEX = Regex("\\s+")

        fun isLrcFileName(fileName: String): Boolean {
            return fileName.trim().lowercase().endsWith(".lrc")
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
