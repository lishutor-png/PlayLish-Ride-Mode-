package com.example.data.storage

import android.content.Context
import android.net.Uri
import com.example.data.model.Track
import com.example.vault.VaultCryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Isolated private storage for Hidden Music Vault.
 *
 * - Stores encrypted metadata inside app private `filesDir/vault_private/`.
 * - Completely separate from `saved_tracks.json`, `saved_playlists.json`, and `playback_state.json`.
 * - Never copies or deletes physical audio files on user storage.
 */
class VaultStorage(private val context: Context) {

    val cryptoManager = VaultCryptoManager(context)

    private val privateDir: File by lazy {
        File(context.filesDir, "vault_private").apply {
            if (!exists()) mkdirs()
        }
    }

    private val vaultTracksFile: File by lazy { File(privateDir, "vault_tracks.enc") }
    private val vaultAuthFile: File by lazy { File(privateDir, "vault_auth.enc") }
    private val vaultStateFile: File by lazy { File(privateDir, "vault_state.enc") }
    private val vaultFavoritesFile: File by lazy { File(privateDir, "vault_favorites.enc") }

    data class VaultPlaybackState(
        val isShuffleEnabled: Boolean = false,
        val sequence: List<String> = emptyList(),
        val activePosition: Int = 0,
        val currentTrackId: String? = null,
        val currentPositionMs: Long = 0L
    )

    suspend fun loadPinRecord(): VaultCryptoManager.PinHashRecord? = withContext(Dispatchers.IO) {
        if (!vaultAuthFile.exists()) return@withContext null
        try {
            val decrypted = cryptoManager.decrypt(vaultAuthFile.readBytes()) ?: return@withContext null
            val json = JSONObject(String(decrypted, StandardCharsets.UTF_8))
            val salt = json.optString("salt", "")
            val hash = json.optString("hash", "")
            if (salt.isBlank() || hash.isBlank()) return@withContext null
            VaultCryptoManager.PinHashRecord(
                saltBase64 = salt,
                hashBase64 = hash,
                iterations = json.optInt("iterations", 100_000),
                failedAttempts = json.optInt("failedAttempts", 0),
                lockoutUntilEpochMs = json.optLong("lockoutUntilEpochMs", 0L)
            )
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun savePinRecord(record: VaultCryptoManager.PinHashRecord) = withContext(Dispatchers.IO) {
        try {
            val obj = JSONObject().apply {
                put("salt", record.saltBase64)
                put("hash", record.hashBase64)
                put("iterations", record.iterations)
                put("failedAttempts", record.failedAttempts)
                put("lockoutUntilEpochMs", record.lockoutUntilEpochMs)
            }
            val encrypted = cryptoManager.encrypt(obj.toString().toByteArray(StandardCharsets.UTF_8))
            writeAtomically(vaultAuthFile, encrypted)
        } catch (_: Throwable) {}
    }

    suspend fun hasConfiguredPin(): Boolean = loadPinRecord() != null

    suspend fun loadVaultTracks(): List<Track> = withContext(Dispatchers.IO) {
        if (!vaultTracksFile.exists()) return@withContext emptyList()
        try {
            val decrypted = cryptoManager.decrypt(vaultTracksFile.readBytes()) ?: return@withContext emptyList()
            val jsonArray = JSONArray(String(decrypted, StandardCharsets.UTF_8))
            val list = mutableListOf<Track>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    Track(
                        id = obj.getString("id"),
                        title = obj.optString("title", "Audio Privat"),
                        artist = obj.optString("artist", "Artis Tidak Diketahui"),
                        album = obj.optString("album", "Vault"),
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
                        category = obj.optString("category", "Vault"),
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
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun saveVaultTracks(tracks: List<Track>) = withContext(Dispatchers.IO) {
        try {
            val jsonArray = JSONArray()
            for (track in tracks) {
                val obj = JSONObject()
                obj.put("id", track.id)
                obj.put("title", track.title)
                obj.put("artist", track.artist)
                obj.put("album", track.album)
                obj.put("durationMs", track.durationMs)
                obj.put("uri", track.uri ?: JSONObject.NULL)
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
            val encrypted = cryptoManager.encrypt(jsonArray.toString().toByteArray(StandardCharsets.UTF_8))
            writeAtomically(vaultTracksFile, encrypted)
        } catch (_: Throwable) {}
    }

    suspend fun loadVaultPlaybackState(): VaultPlaybackState = withContext(Dispatchers.IO) {
        if (!vaultStateFile.exists()) return@withContext VaultPlaybackState()
        try {
            val decrypted = cryptoManager.decrypt(vaultStateFile.readBytes()) ?: return@withContext VaultPlaybackState()
            val obj = JSONObject(String(decrypted, StandardCharsets.UTF_8))
            val seqArr = obj.optJSONArray("sequence") ?: JSONArray()
            val seq = mutableListOf<String>()
            for (i in 0 until seqArr.length()) {
                val id = seqArr.optString(i, "")
                if (id.isNotBlank()) seq.add(id)
            }
            VaultPlaybackState(
                isShuffleEnabled = obj.optBoolean("isShuffleEnabled", false),
                sequence = seq,
                activePosition = obj.optInt("activePosition", 0),
                currentTrackId = if (obj.has("currentTrackId") && !obj.isNull("currentTrackId")) {
                    obj.getString("currentTrackId")
                } else null,
                currentPositionMs = obj.optLong("currentPositionMs", 0L).coerceAtLeast(0L)
            )
        } catch (_: Throwable) {
            VaultPlaybackState()
        }
    }

    suspend fun saveVaultPlaybackState(state: VaultPlaybackState) = withContext(Dispatchers.IO) {
        try {
            val obj = JSONObject().apply {
                put("isShuffleEnabled", state.isShuffleEnabled)
                put("activePosition", state.activePosition)
                put("currentTrackId", state.currentTrackId ?: JSONObject.NULL)
                put("currentPositionMs", state.currentPositionMs.coerceAtLeast(0L))
                val seqArr = JSONArray()
                for (id in state.sequence) seqArr.put(id)
                put("sequence", seqArr)
            }
            val encrypted = cryptoManager.encrypt(obj.toString().toByteArray(StandardCharsets.UTF_8))
            writeAtomically(vaultStateFile, encrypted)
        } catch (_: Throwable) {}
    }

    suspend fun loadVaultFavoriteTrackIds(): List<String> = withContext(Dispatchers.IO) {
        if (!vaultFavoritesFile.exists()) return@withContext emptyList()
        try {
            val decrypted = cryptoManager.decrypt(vaultFavoritesFile.readBytes()) ?: return@withContext emptyList()
            val arr = JSONArray(String(decrypted, StandardCharsets.UTF_8))
            val result = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val id = arr.optString(i, "")
                if (id.isNotBlank() && id !in result) result.add(id)
            }
            result
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun saveVaultFavoriteTrackIds(trackIds: List<String>) = withContext(Dispatchers.IO) {
        try {
            val arr = JSONArray()
            for (id in trackIds.distinct()) {
                if (id.isNotBlank()) arr.put(id)
            }
            val encrypted = cryptoManager.encrypt(arr.toString().toByteArray(StandardCharsets.UTF_8))
            writeAtomically(vaultFavoritesFile, encrypted)
        } catch (_: Throwable) {}
    }

    /**
     * Checks whether a Vault track's backing audio URI/file is still accessible with current permissions.
     */
    fun isTrackSourceAccessible(track: Track): Boolean {
        if (!track.isDeviceFile) return true
        val uriStr = track.uri?.trim().orEmpty()
        if (uriStr.isBlank()) return false

        val parsed = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return false
        return when (parsed.scheme?.lowercase()) {
            "file", null -> {
                val path = parsed.path ?: uriStr
                val file = File(path)
                file.exists() && file.isFile && file.canRead() && file.length() > 0L
            }
            "content" -> {
                try {
                    context.contentResolver.openFileDescriptor(parsed, "r")?.use { pfd ->
                        pfd.statSize != 0L
                    } ?: false
                } catch (_: SecurityException) {
                    false
                } catch (_: Throwable) {
                    try {
                        context.contentResolver.openInputStream(parsed)?.use { true } ?: false
                    } catch (_: Throwable) {
                        false
                    }
                }
            }
            else -> false
        }
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
    }
}
