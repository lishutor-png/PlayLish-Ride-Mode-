package com.example

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.lyrics.LyricsAutoLoader
import com.example.data.model.LyricsParser
import com.example.data.model.Track
import com.example.data.repository.MusicRepository
import com.example.ui.components.TrackSelectionBar
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.MusicPlayerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileNotFoundException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class VaultMultiDeleteAndSmartSyncTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var testDir: File
    private val createdStores = mutableListOf<ViewModelStore>()

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        File(app.filesDir, "vault_private").deleteRecursively()
        File(app.filesDir, "saved_tracks.json").delete()
        File(app.filesDir, "saved_playlists.json").delete()
        File(app.filesDir, "playback_state.json").delete()
        File(app.filesDir, "saved_lrc_folders.json").delete()
        File(app.filesDir, "track_fingerprints.json").delete()
        LyricsAutoLoader(app).clearDiagnostics()
        testDir = File(app.cacheDir, "vault_sync_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        createdStores.forEach { it.clear() }
        createdStores.clear()
        testDir.deleteRecursively()
        ShadowLooper.idleMainLooper()
    }

    private fun createViewModel(): MusicPlayerViewModel {
        val store = ViewModelStore()
        createdStores.add(store)
        val factory = ViewModelProvider.AndroidViewModelFactory(app)
        val vm = ViewModelProvider(store, factory)[MusicPlayerViewModel::class.java]
        pumpUntil { vm.uiState.value.isInitialDataLoaded }
        return vm
    }

    private fun pumpUntil(timeoutMs: Long = 5000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            if (predicate()) return
            Thread.sleep(20L)
        }
        ShadowLooper.idleMainLooper()
        assertTrue("Condition did not become true within ${timeoutMs}ms", predicate())
    }

    private fun unlockVault(vm: MusicPlayerViewModel) {
        vm.setupVaultPin("1234", "1234")
        pumpUntil { vm.uiState.value.isVaultPinConfigured && vm.uiState.value.isVaultUnlocked }
    }

    @Test
    fun `01_all updated logo assets resolve including monochrome and notification icons`() {
        val requiredFiles = listOf(
            "src/main/res/drawable-nodpi/ic_playlish_symbol_bitmap.png",
            "src/main/res/drawable-nodpi/ic_playlish_monochrome.png",
            "src/main/res/drawable-nodpi/ic_playlish_notif_small.png",
            "src/main/res/drawable/ic_playlish_ride_logo.png",
            "src/main/res/mipmap-mdpi/ic_launcher.png",
            "src/main/res/mipmap-hdpi/ic_launcher.png",
            "src/main/res/mipmap-xhdpi/ic_launcher.png",
            "src/main/res/mipmap-xxhdpi/ic_launcher.png",
            "src/main/res/mipmap-xxxhdpi/ic_launcher.png",
            "src/main/res/mipmap-xxxhdpi/ic_launcher_round.png"
        )
        requiredFiles.forEach { path ->
            val f = File(path)
            assertTrue("Missing logo asset: $path", f.exists() && f.length() > 100L)
        }

        // Verify new uploaded symbol has transparent background corners (not opaque black box)
        val symbolBitmap = BitmapFactory.decodeFile("src/main/res/drawable-nodpi/ic_playlish_symbol_bitmap.png")
        assertNotNull(symbolBitmap)
        val cornerAlpha = android.graphics.Color.alpha(symbolBitmap.getPixel(0, 0))
        assertEquals("New logo corners must stay transparent", 0, cornerAlpha)

        // Old vector XML files must be replaced so no stale upright PL silhouette remains
        assertFalse(File("src/main/res/drawable/ic_playlish_monochrome.xml").exists())
        assertFalse(File("src/main/res/drawable/ic_playlish_notif_small.xml").exists())

        assertTrue(app.resources.getIdentifier("ic_playlish_monochrome", "drawable", app.packageName) != 0)
        assertTrue(app.resources.getIdentifier("ic_playlish_notif_small", "drawable", app.packageName) != 0)
        assertTrue(app.resources.getIdentifier("ic_playlish_symbol_bitmap", "drawable", app.packageName) != 0)
    }

    @Test
    fun `02_track selection bar renders red delete button and invokes callback`() {
        var deleteClicked = false
        composeTestRule.setContent {
            MyApplicationTheme {
                TrackSelectionBar(
                    selectedCount = 2,
                    totalVisibleCount = 3,
                    isAllSelected = false,
                    tagPrefix = "vault",
                    onSelectAllToggle = {},
                    onClearSelection = {},
                    onDeleteSelected = { deleteClicked = true },
                    deleteContentDescription = "Keluarkan lagu terpilih dari Vault"
                )
            }
        }

        composeTestRule.onNodeWithTag("vault_selection_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vault_selection_delete_btn")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        assertTrue("Delete button callback must fire", deleteClicked)
    }

    @Test
    fun `03_vault multi select batch delete removes selected entries non destructively and clears favorites`() = runBlocking {
        val audioFileA = File(testDir, "VaultSongA.mp3").apply { writeBytes("AUDIO_BYTES_VAULT_A_1234567890".toByteArray()) }
        val audioFileB = File(testDir, "VaultSongB.mp3").apply { writeBytes("AUDIO_BYTES_VAULT_B_1234567890".toByteArray()) }
        val audioFileC = File(testDir, "VaultSongC.mp3").apply { writeBytes("AUDIO_BYTES_VAULT_C_1234567890".toByteArray()) }

        val vm = createViewModel()
        unlockVault(vm)

        vm.addDirectTrackToVaultForTesting(
            Track(id = "v_del_a", title = "Vault A", artist = "Art", album = "Al", durationMs = 120_000L, uri = Uri.fromFile(audioFileA).toString(), category = "Vault")
        )
        vm.addDirectTrackToVaultForTesting(
            Track(id = "v_del_b", title = "Vault B", artist = "Art", album = "Al", durationMs = 130_000L, uri = Uri.fromFile(audioFileB).toString(), category = "Vault")
        )
        vm.addDirectTrackToVaultForTesting(
            Track(id = "v_del_c", title = "Vault C", artist = "Art", album = "Al", durationMs = 140_000L, uri = Uri.fromFile(audioFileC).toString(), category = "Vault")
        )
        pumpUntil { vm.uiState.value.vaultTracks.size == 3 }

        vm.toggleVaultFavorite("v_del_a")
        vm.toggleVaultFavorite("v_del_c")
        pumpUntil { vm.uiState.value.vaultFavoriteTrackIds == setOf("v_del_a", "v_del_c") }

        vm.toggleVaultTrackSelection("v_del_a")
        vm.toggleVaultTrackSelection("v_del_b")
        assertTrue(vm.uiState.value.isVaultSelectionMode)
        assertEquals(setOf("v_del_a", "v_del_b"), vm.uiState.value.selectedVaultTrackIds)

        vm.promptDeleteSelectedVaultTracks()
        assertTrue(vm.uiState.value.showDeleteSelectedVaultDialog)

        vm.confirmDeleteSelectedVaultTracks()
        pumpUntil { vm.uiState.value.vaultTracks.size == 1 }

        assertEquals(listOf("v_del_c"), vm.uiState.value.vaultTracks.map { it.id })
        assertEquals(setOf("v_del_c"), vm.uiState.value.vaultFavoriteTrackIds)
        assertFalse(vm.uiState.value.isVaultSelectionMode)
        assertFalse(vm.uiState.value.showDeleteSelectedVaultDialog)
        assertTrue(vm.uiState.value.selectedVaultTrackIds.isEmpty())
        assertTrue(vm.uiState.value.vaultStatusMessage?.contains("tidak dihapus") == true)

        // Original audio files on device MUST remain untouched
        assertTrue(audioFileA.exists())
        assertTrue(audioFileB.exists())
        assertTrue(audioFileC.exists())
    }

    @Test
    fun `04_main mode multi select batch delete removes selected tracks non destructively`() = runBlocking {
        val file1 = File(testDir, "MainOne.mp3").apply { writeBytes("MAIN_BYTES_1".toByteArray()) }
        val file2 = File(testDir, "MainTwo.mp3").apply { writeBytes("MAIN_BYTES_2".toByteArray()) }
        val file3 = File(testDir, "MainThree.mp3").apply { writeBytes("MAIN_BYTES_3".toByteArray()) }

        val repo = MusicRepository(app)
        repo.saveTracks(
            listOf(
                Track(id = "m_1", title = "One", artist = "A", album = "X", durationMs = 100_000L, uri = Uri.fromFile(file1).toString()),
                Track(id = "m_2", title = "Two", artist = "A", album = "X", durationMs = 100_000L, uri = Uri.fromFile(file2).toString()),
                Track(id = "m_3", title = "Three", artist = "A", album = "X", durationMs = 100_000L, uri = Uri.fromFile(file3).toString())
            )
        )
        val vm = createViewModel()
        pumpUntil { vm.allTracks.value.size == 3 }

        vm.toggleMainTrackSelection("m_1")
        vm.toggleMainTrackSelection("m_3")
        vm.promptDeleteSelectedMainTracks()
        assertTrue(vm.uiState.value.showDeleteSelectedMainDialog)

        vm.confirmDeleteSelectedMainTracks()
        pumpUntil { vm.allTracks.value.size == 1 }

        assertEquals(listOf("m_2"), vm.allTracks.value.map { it.id })
        assertFalse(vm.uiState.value.isMainSelectionMode)
        assertFalse(vm.uiState.value.showDeleteSelectedMainDialog)
        assertTrue(file1.exists())
        assertTrue(file2.exists())
        assertTrue(file3.exists())
    }

    @Test
    fun `05_vault prevents duplicate songs by same URI and by renamed identical content`() = runBlocking {
        val identicalPayload = "IDENTICAL_MP3_PAYLOAD_VAULT_DEDUP_CHECK_987654321".repeat(8).toByteArray()
        val origFile = File(testDir, "OriginalVault.mp3").apply { writeBytes(identicalPayload) }
        val renamedCopy = File(testDir, "RenamedCopyVault.mp3").apply { writeBytes(identicalPayload) }
        val origUri = Uri.fromFile(origFile)
        val copyUri = Uri.fromFile(renamedCopy)

        val vm = createViewModel()
        unlockVault(vm)

        vm.importVaultAudioFiles(listOf(origUri))
        pumpUntil { vm.uiState.value.vaultTracks.size == 1 }

        // Re-importing the exact same URI must be blocked
        vm.clearVaultStatusMessage()
        vm.importVaultAudioFiles(listOf(origUri))
        pumpUntil { vm.uiState.value.vaultStatusMessage != null }
        assertEquals(1, vm.uiState.value.vaultTracks.size)
        assertTrue(vm.uiState.value.vaultStatusMessage!!.contains("duplikat", ignoreCase = true) ||
            vm.uiState.value.vaultStatusMessage!!.contains("sudah ada", ignoreCase = true))

        // Importing a renamed copy with identical bytes must also be blocked (isolated Vault SHA-256 check)
        vm.clearVaultStatusMessage()
        vm.importVaultAudioFiles(listOf(copyUri))
        pumpUntil { vm.uiState.value.vaultStatusMessage != null }
        assertEquals(1, vm.uiState.value.vaultTracks.size)

        // Moving a duplicate track from Main Library into Vault must also be blocked
        vm.clearVaultStatusMessage()
        vm.addTrackToVaultFromMainLibrary(
            Track(
                id = "main_dup_copy",
                title = "Renamed Copy",
                artist = "Unknown",
                album = "Unknown",
                durationMs = 150_000L,
                uri = copyUri.toString()
            )
        )
        pumpUntil { vm.uiState.value.vaultStatusMessage != null }
        assertEquals(1, vm.uiState.value.vaultTracks.size)
        assertTrue(vm.uiState.value.vaultStatusMessage!!.contains("identik", ignoreCase = true))
    }

    @Test
    fun `06_smart folder LRC sync skips existing audio and loaded lyrics while auto attaching missing LRC`() = runBlocking {
        val authority = "com.example.test.smartfolder.${System.nanoTime()}"
        val songNeedLrc = File(testDir, "Separuh Aku.mp3").apply { writeBytes("AUDIO_SEPARUH_AKU_UNIQUE".toByteArray()) }
        val songHasLrc = File(testDir, "Sudah Ada.mp3").apply { writeBytes("AUDIO_SUDAH_ADA_UNIQUE".toByteArray()) }
        val lrcNeed = File(testDir, "separuh aku.lrc").apply {
            writeText("[00:01.00]Baris pertama\n[00:05.00]Baris kedua\n")
        }
        val lrcExisting = File(testDir, "Sudah Ada.lrc").apply {
            writeText("[00:01.00]Lirik versi folder yang tidak boleh menimpa\n")
        }

        val docMap = mapOf(
            "root/Separuh Aku.mp3" to Triple(songNeedLrc, "audio/mpeg", "Separuh Aku.mp3"),
            "root/Sudah Ada.mp3" to Triple(songHasLrc, "audio/mpeg", "Sudah Ada.mp3"),
            "root/separuh aku.lrc" to Triple(lrcNeed, "application/octet-stream", "separuh aku.lrc"),
            "root/Sudah Ada.lrc" to Triple(lrcExisting, "application/octet-stream", "Sudah Ada.lrc")
        )

        val provider = FakeTreeDocumentProvider(docMap)
        val info = ProviderInfo().apply {
            this.authority = authority
            exported = true
            grantUriPermissions = true
        }
        provider.attachInfo(app, info)
        val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "root")
        val existingNeedUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "root/Separuh Aku.mp3")
        val existingHasUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "root/Sudah Ada.mp3")

        val originalLyrics = "[00:01.00]Lirik asli yang sudah terpasang\n[00:06.00]Tetap utuh\n"
        val repo = MusicRepository(app)
        repo.saveTracks(
            listOf(
                Track(
                    id = "t_need_lrc",
                    title = "Separuh Aku",
                    artist = "Noah",
                    album = "Album",
                    durationMs = 200_000L,
                    uri = existingNeedUri.toString(),
                    sourceFileName = "Separuh Aku.mp3",
                    rawLyrics = null
                ),
                Track(
                    id = "t_has_lrc",
                    title = "Sudah Ada",
                    artist = "Band",
                    album = "Album",
                    durationMs = 210_000L,
                    uri = existingHasUri.toString(),
                    sourceFileName = "Sudah Ada.mp3",
                    rawLyrics = originalLyrics
                )
            )
        )
        val vm = createViewModel()
        pumpUntil { vm.allTracks.value.size == 2 }

        // Register provider after ViewModel startup so lyrics are strictly missing until folder sync runs
        ShadowContentResolver.registerProviderInternal(authority, provider)

        // Select folder with BOTH audio import & LRC sync enabled
        vm.onLrcFolderSelected(treeUri = treeUri, forVaultOnly = false, importAudioFromFolder = true)
        pumpUntil { vm.uiState.value.importStatusMessage != null }

        // 1. Existing audio files MUST NOT be duplicated
        assertEquals(2, vm.allTracks.value.size)

        // 2. Existing song missing lyrics MUST automatically receive the case-insensitive matching LRC
        val updatedNeed = vm.allTracks.value.first { it.id == "t_need_lrc" }
        assertTrue(LyricsParser.parse(updatedNeed.rawLyrics).size == 2)
        assertTrue(updatedNeed.rawLyrics!!.contains("Baris pertama"))

        // 3. Existing song that already had lyrics MUST NOT be overwritten
        val updatedHas = vm.allTracks.value.first { it.id == "t_has_lrc" }
        assertEquals(originalLyrics, updatedHas.rawLyrics)

        val msg = vm.uiState.value.importStatusMessage!!
        assertTrue("Expected auto-match notice, got: $msg", msg.contains(".LRC otomatis", ignoreCase = true))
        assertTrue("Expected duplicate skip notice, got: $msg", msg.contains("duplikat dilewati", ignoreCase = true))
        assertTrue("Expected already-loaded LRC skip notice, got: $msg", msg.contains("sudah terpasang dilewati", ignoreCase = true))
    }

    private class FakeTreeDocumentProvider(
        private val docs: Map<String, Triple<File, String, String>>
    ) : ContentProvider() {
        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
            val path = uri.toString()
            return if (path.endsWith("/children")) {
                val cols = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE
                )
                MatrixCursor(cols).apply {
                    docs.forEach { (docId, meta) ->
                        addRow(arrayOf<Any>(docId, meta.third, meta.second, meta.first.length()))
                    }
                }
            } else {
                val decodedDocId = Uri.decode(uri.lastPathSegment ?: "root")
                val meta = docs[decodedDocId]
                val cols = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    OpenableColumns.DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    OpenableColumns.SIZE
                )
                MatrixCursor(cols).apply {
                    if (meta != null) {
                        addRow(arrayOf<Any>(decodedDocId, meta.third, meta.second, meta.first.length()))
                    } else {
                        addRow(arrayOf<Any>("root", "MusicFolder", DocumentsContract.Document.MIME_TYPE_DIR, 0L))
                    }
                }
            }
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val decodedDocId = Uri.decode(uri.lastPathSegment ?: "")
            val meta = docs[decodedDocId] ?: throw FileNotFoundException("Not found: $uri")
            return ParcelFileDescriptor.open(meta.first, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun getType(uri: Uri): String? {
            val decodedDocId = Uri.decode(uri.lastPathSegment ?: "")
            return docs[decodedDocId]?.second ?: DocumentsContract.Document.MIME_TYPE_DIR
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
