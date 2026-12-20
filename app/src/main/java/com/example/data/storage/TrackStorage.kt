package com.example.data.storage

import android.content.Context
import com.example.data.model.Playlist
import com.example.data.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class TrackStorage(private val context: Context) {

    private val tracksFile = File(context.filesDir, "saved_tracks.json")
    private val playlistsFile = File(context.filesDir, "saved_playlists.json")

    suspend fun loadSavedTracks(): List<Track> = withContext(Dispatchers.IO) {
        if (!tracksFile.exists()) return@withContext emptyList()
        try {
            val jsonStr = tracksFile.readText()
            val jsonArray = JSONArray(jsonStr)
            val list = mutableListOf<Track>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    Track(
                        id = obj.getString("id"),
                        title = obj.optString("title", "Unknown Title"),
                        artist = obj.optString("artist", "Unknown Artist"),
                        album = obj.optString("album", "Unknown Album"),
                        durationMs = obj.optLong("durationMs", 0L),
                        uri = if (obj.has("uri") && !obj.isNull("uri")) obj.getString("uri") else null,
                        format = obj.optString("format", "MP3"),
                        sampleRateKHz = obj.optDouble("sampleRateKHz", 44.1).toFloat(),
                        bitDepth = obj.optInt("bitDepth", 16),
                        bitrateKbps = obj.optInt("bitrateKbps", 320),
                        isHiRes = obj.optBoolean("isHiRes", false),
                        rawLyrics = if (obj.has("rawLyrics") && !obj.isNull("rawLyrics")) obj.getString("rawLyrics") else null,
                        lyricsUri = if (obj.has("lyricsUri") && !obj.isNull("lyricsUri")) obj.getString("lyricsUri") else null,
                        sourceFileName = if (obj.has("sourceFileName") && !obj.isNull("sourceFileName")) obj.getString("sourceFileName") else null,
                        isManualLyrics = obj.optBoolean("isManualLyrics", false),
                        albumArtUri = if (obj.has("albumArtUri") && !obj.isNull("albumArtUri")) obj.getString("albumArtUri") else null,
                        category = obj.optString("category", "Semua"),
                        accentColor = obj.optLong("accentColor", 0xFFFF6D00),
                        isDeviceFile = obj.optBoolean("isDeviceFile", true),
                        synthScaleType = obj.optInt("synthScaleType", 0),
                        replayGainDb = obj.optDouble("replayGainDb", 0.0).toFloat(),
                        integratedLufs = if (obj.has("integratedLufs") && !obj.isNull("integratedLufs")) {
                            obj.optDouble("integratedLufs").toFloat()
                        } else null,
                        truePeakDbtp = if (obj.has("truePeakDbtp") && !obj.isNull("truePeakDbtp")) {
                            obj.optDouble("truePeakDbtp").toFloat()
                        } else null,
                        loudnessAnalyzed = obj.optBoolean("loudnessAnalyzed", false),
                        addedAtEpochMs = obj.optLong("addedAtEpochMs", 0L)
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun saveTracks(tracks: List<Track>) = withContext(Dispatchers.IO) {
        try {
            val jsonArray = JSONArray()
            for (track in tracks) {
                val obj = JSONObject()
                obj.put("id", track.id)
                obj.put("title", track.title)
                obj.put("artist", track.artist)
                obj.put("album", track.album)
                obj.put("durationMs", track.durationMs)
                obj.put("uri", track.uri)
                obj.put("format", track.format)
                obj.put("sampleRateKHz", track.sampleRateKHz.toDouble())
                obj.put("bitDepth", track.bitDepth)
                obj.put("bitrateKbps", track.bitrateKbps)
                obj.put("isHiRes", track.isHiRes)
                obj.put("rawLyrics", track.rawLyrics ?: JSONObject.NULL)
                obj.put("lyricsUri", track.lyricsUri ?: JSONObject.NULL)
                obj.put("sourceFileName", track.sourceFileName ?: JSONObject.NULL)
                obj.put("isManualLyrics", track.isManualLyrics)
                obj.put("albumArtUri", track.albumArtUri ?: JSONObject.NULL)
                obj.put("category", track.category)
                obj.put("accentColor", track.accentColor)
                obj.put("isDeviceFile", track.isDeviceFile)
                obj.put("synthScaleType", track.synthScaleType)
                obj.put("replayGainDb", track.replayGainDb.toDouble())
                obj.put("integratedLufs", track.integratedLufs?.toDouble() ?: JSONObject.NULL)
                obj.put("truePeakDbtp", track.truePeakDbtp?.toDouble() ?: JSONObject.NULL)
                obj.put("loudnessAnalyzed", track.loudnessAnalyzed)
                obj.put("addedAtEpochMs", track.addedAtEpochMs)
                jsonArray.put(obj)
            }
            tracksFile.writeText(jsonArray.toString())
        } catch (_: Exception) {}
    }

    suspend fun loadPlaylists(): List<Playlist> = withContext(Dispatchers.IO) {
        if (!playlistsFile.exists()) {
            // Default starter playlist
            val defaultPlaylists = listOf(
                Playlist(
                    id = "pl_favorites",
                    name = "Favorit Saya",
                    description = "Kumpulan lagu yang paling disukai",
                    trackIds = emptyList()
                )
            )
            savePlaylists(defaultPlaylists)
            return@withContext defaultPlaylists
        }
        try {
            val jsonStr = playlistsFile.readText()
            val jsonArray = JSONArray(jsonStr)
            val list = mutableListOf<Playlist>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val trackIdsArray = obj.optJSONArray("trackIds") ?: JSONArray()
                val trackIds = mutableListOf<String>()
                for (j in 0 until trackIdsArray.length()) {
                    trackIds.add(trackIdsArray.getString(j))
                }
                list.add(
                    Playlist(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        description = obj.optString("description", ""),
                        trackIds = trackIds,
                        iconName = obj.optString("iconName", "playlist"),
                        createdAtEpoch = obj.optLong("createdAtEpoch", System.currentTimeMillis())
                    )
                )
            }
            if (list.isEmpty()) {
                listOf(
                    Playlist(
                        id = "pl_favorites",
                        name = "Favorit Saya",
                        description = "Kumpulan lagu yang paling disukai",
                        trackIds = emptyList()
                    )
                )
            } else {
                list
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun savePlaylists(playlists: List<Playlist>) = withContext(Dispatchers.IO) {
        try {
            val jsonArray = JSONArray()
            for (playlist in playlists) {
                val obj = JSONObject()
                obj.put("id", playlist.id)
                obj.put("name", playlist.name)
                obj.put("description", playlist.description)
                val trackIdsArray = JSONArray()
                for (tid in playlist.trackIds) {
                    trackIdsArray.put(tid)
                }
                obj.put("trackIds", trackIdsArray)
                obj.put("iconName", playlist.iconName)
                obj.put("createdAtEpoch", playlist.createdAtEpoch)
                jsonArray.put(obj)
            }
            playlistsFile.writeText(jsonArray.toString())
        } catch (_: Exception) {}
    }

    data class PersistedTabQueue(
        val isShuffleEnabled: Boolean,
        val sequence: List<String>,
        val activePosition: Int
    )

    data class PersistedPlaybackState(
        val currentTrackId: String? = null,
        val currentPositionMs: Long = 0L,
        val activePlaybackTabKey: String = "category_Semua",
        val selectedCategory: String = "Semua",
        val selectedPlaylistId: String? = null,
        val repeatMode: String = "ALL",
        val tabQueues: Map<String, PersistedTabQueue> = emptyMap()
    )

    private val playbackStateFile = File(context.filesDir, "playback_state.json")

    suspend fun loadPlaybackState(): PersistedPlaybackState? = withContext(Dispatchers.IO) {
        if (!playbackStateFile.exists()) return@withContext null
        try {
            val jsonStr = playbackStateFile.readText()
            if (jsonStr.isBlank()) return@withContext null
            val obj = JSONObject(jsonStr)
            val currentTrackId = if (obj.has("currentTrackId") && !obj.isNull("currentTrackId")) {
                obj.getString("currentTrackId")
            } else null
            val currentPositionMs = obj.optLong("currentPositionMs", 0L).coerceAtLeast(0L)
            val activePlaybackTabKey = obj.optString("activePlaybackTabKey", "category_Semua")
            val selectedCategory = obj.optString("selectedCategory", "Semua")
            val selectedPlaylistId = if (obj.has("selectedPlaylistId") && !obj.isNull("selectedPlaylistId")) {
                obj.getString("selectedPlaylistId")
            } else null
            val repeatMode = obj.optString("repeatMode", "ALL")

            val queuesObj = obj.optJSONObject("tabQueues") ?: JSONObject()
            val tabQueues = mutableMapOf<String, PersistedTabQueue>()
            val keys = queuesObj.keys()
            while (keys.hasNext()) {
                val tabKey = keys.next()
                val qObj = queuesObj.optJSONObject(tabKey) ?: continue
                val isShuffle = qObj.optBoolean("isShuffleEnabled", false)
                val activePos = qObj.optInt("activePosition", 0)
                val seqArr = qObj.optJSONArray("sequence") ?: JSONArray()
                val seq = mutableListOf<String>()
                for (i in 0 until seqArr.length()) {
                    val tid = seqArr.optString(i, "")
                    if (tid.isNotBlank()) seq.add(tid)
                }
                tabQueues[tabKey] = PersistedTabQueue(
                    isShuffleEnabled = isShuffle,
                    sequence = seq,
                    activePosition = activePos
                )
            }

            PersistedPlaybackState(
                currentTrackId = currentTrackId,
                currentPositionMs = currentPositionMs,
                activePlaybackTabKey = activePlaybackTabKey,
                selectedCategory = selectedCategory,
                selectedPlaylistId = selectedPlaylistId,
                repeatMode = repeatMode,
                tabQueues = tabQueues
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun savePlaybackState(state: PersistedPlaybackState) = withContext(Dispatchers.IO) {
        try {
            val obj = JSONObject()
            obj.put("currentTrackId", state.currentTrackId ?: JSONObject.NULL)
            obj.put("currentPositionMs", state.currentPositionMs.coerceAtLeast(0L))
            obj.put("activePlaybackTabKey", state.activePlaybackTabKey)
            obj.put("selectedCategory", state.selectedCategory)
            obj.put("selectedPlaylistId", state.selectedPlaylistId ?: JSONObject.NULL)
            obj.put("repeatMode", state.repeatMode)

            val queuesObj = JSONObject()
            for ((tabKey, tabQueue) in state.tabQueues) {
                val qObj = JSONObject()
                qObj.put("isShuffleEnabled", tabQueue.isShuffleEnabled)
                qObj.put("activePosition", tabQueue.activePosition)
                val seqArr = JSONArray()
                for (tid in tabQueue.sequence) {
                    seqArr.put(tid)
                }
                qObj.put("sequence", seqArr)
                queuesObj.put(tabKey, qObj)
            }
            obj.put("tabQueues", queuesObj)

            playbackStateFile.writeText(obj.toString())
        } catch (_: Exception) {}
    }

    data class AudioFingerprintRecord(
        val trackId: String,
        val uri: String? = null,
        val fileSizeBytes: Long = -1L,
        val lastModifiedMs: Long = -1L,
        val durationMs: Long = 0L,
        val fileSha256: String? = null,
        val audioStreamSha256: String? = null,
        val acousticSignature: String? = null,
        val updatedAtEpochMs: Long = System.currentTimeMillis()
    )

    private val fingerprintsFile = File(context.filesDir, "track_fingerprints.json")

    suspend fun loadAudioFingerprints(): Map<String, AudioFingerprintRecord> = withContext(Dispatchers.IO) {
        if (!fingerprintsFile.exists()) return@withContext emptyMap()
        try {
            val jsonStr = fingerprintsFile.readText()
            if (jsonStr.isBlank()) return@withContext emptyMap()
            val jsonArray = JSONArray(jsonStr)
            val result = mutableMapOf<String, AudioFingerprintRecord>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val trackId = obj.optString("trackId", "")
                if (trackId.isBlank()) continue
                result[trackId] = AudioFingerprintRecord(
                    trackId = trackId,
                    uri = if (obj.has("uri") && !obj.isNull("uri")) obj.getString("uri") else null,
                    fileSizeBytes = obj.optLong("fileSizeBytes", -1L),
                    lastModifiedMs = obj.optLong("lastModifiedMs", -1L),
                    durationMs = obj.optLong("durationMs", 0L),
                    fileSha256 = if (obj.has("fileSha256") && !obj.isNull("fileSha256")) obj.getString("fileSha256") else null,
                    audioStreamSha256 = if (obj.has("audioStreamSha256") && !obj.isNull("audioStreamSha256")) obj.getString("audioStreamSha256") else null,
                    acousticSignature = if (obj.has("acousticSignature") && !obj.isNull("acousticSignature")) obj.getString("acousticSignature") else null,
                    updatedAtEpochMs = obj.optLong("updatedAtEpochMs", 0L)
                )
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun saveAudioFingerprints(records: Map<String, AudioFingerprintRecord>) = withContext(Dispatchers.IO) {
        try {
            val jsonArray = JSONArray()
            for (rec in records.values) {
                val obj = JSONObject()
                obj.put("trackId", rec.trackId)
                obj.put("uri", rec.uri ?: JSONObject.NULL)
                obj.put("fileSizeBytes", rec.fileSizeBytes)
                obj.put("lastModifiedMs", rec.lastModifiedMs)
                obj.put("durationMs", rec.durationMs)
                obj.put("fileSha256", rec.fileSha256 ?: JSONObject.NULL)
                obj.put("audioStreamSha256", rec.audioStreamSha256 ?: JSONObject.NULL)
                obj.put("acousticSignature", rec.acousticSignature ?: JSONObject.NULL)
                obj.put("updatedAtEpochMs", rec.updatedAtEpochMs)
                jsonArray.put(obj)
            }
            val tmpFile = File(context.filesDir, "track_fingerprints.json.tmp")
            tmpFile.writeText(jsonArray.toString())
            if (!tmpFile.renameTo(fingerprintsFile)) {
                fingerprintsFile.writeText(jsonArray.toString())
                tmpFile.delete()
            }
        } catch (_: Exception) {}
    }

    data class PersistedMusicFolder(
        val uriString: String,
        val displayName: String,
        val grantedAtEpochMs: Long = System.currentTimeMillis(),
        val persistedViaFramework: Boolean = false
    )

    private val lrcFolderUrisFile = File(context.filesDir, "saved_lrc_folders.json")

    suspend fun loadPersistedMusicFolders(): List<PersistedMusicFolder> = withContext(Dispatchers.IO) {
        if (!lrcFolderUrisFile.exists()) return@withContext emptyList()
        try {
            val raw = lrcFolderUrisFile.readText()
            if (raw.isBlank()) return@withContext emptyList()
            val arr = JSONArray(raw)
            val out = mutableListOf<PersistedMusicFolder>()
            val seen = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val item = arr.opt(i)
                val folder = when (item) {
                    is JSONObject -> {
                        val uriStr = item.optString("uriString", "")
                        if (uriStr.isBlank()) null
                        else PersistedMusicFolder(
                            uriString = uriStr,
                            displayName = item.optString("displayName", "Folder Musik"),
                            grantedAtEpochMs = item.optLong("grantedAtEpochMs", System.currentTimeMillis()),
                            persistedViaFramework = item.optBoolean("persistedViaFramework", false)
                        )
                    }
                    is String -> {
                        if (item.isBlank()) null
                        else PersistedMusicFolder(
                            uriString = item,
                            displayName = android.net.Uri.decode(item).substringAfterLast(':').substringAfterLast('/').ifBlank { "Folder Musik" },
                            grantedAtEpochMs = System.currentTimeMillis(),
                            persistedViaFramework = false
                        )
                    }
                    else -> null
                }
                if (folder != null && seen.add(folder.uriString)) {
                    out.add(folder)
                }
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun savePersistedMusicFolders(folders: List<PersistedMusicFolder>) = withContext(Dispatchers.IO) {
        try {
            val arr = JSONArray()
            folders.distinctBy { it.uriString }.forEach { folder ->
                arr.put(
                    JSONObject().apply {
                        put("uriString", folder.uriString)
                        put("displayName", folder.displayName)
                        put("grantedAtEpochMs", folder.grantedAtEpochMs)
                        put("persistedViaFramework", folder.persistedViaFramework)
                    }
                )
            }
            lrcFolderUrisFile.writeText(arr.toString())
        } catch (_: Exception) {}
    }

    suspend fun addOrUpdateMusicFolder(folder: PersistedMusicFolder): List<PersistedMusicFolder> = withContext(Dispatchers.IO) {
        val current = loadPersistedMusicFolders().toMutableList()
        val idx = current.indexOfFirst { it.uriString == folder.uriString }
        if (idx >= 0) {
            val prev = current[idx]
            current[idx] = folder.copy(
                persistedViaFramework = folder.persistedViaFramework || prev.persistedViaFramework
            )
        } else if (folder.uriString.isNotBlank()) {
            current.add(folder)
        }
        savePersistedMusicFolders(current)
        current
    }

    suspend fun loadLrcFolderTreeUris(): List<String> = withContext(Dispatchers.IO) {
        loadPersistedMusicFolders().map { it.uriString }
    }

    suspend fun addLrcFolderTreeUri(treeUriString: String): List<String> = withContext(Dispatchers.IO) {
        val label = android.net.Uri.decode(treeUriString).substringAfterLast(':').substringAfterLast('/').ifBlank { "Folder Musik" }
        addOrUpdateMusicFolder(
            PersistedMusicFolder(
                uriString = treeUriString,
                displayName = label
            )
        ).map { it.uriString }
    }
}
