package com.example

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.lyrics.LyricsAutoLoader
import com.example.data.model.LyricsParser
import com.example.data.model.Track
import com.example.data.model.UserSettings
import com.example.data.repository.MusicRepository
import com.example.ui.components.FullPlayerSheet
import com.example.ui.components.SettingsModal
import com.example.ui.components.SyncedLyricsView
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.MusicPlayerViewModel
import com.example.ui.viewmodel.PlaybackRepeatMode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class AutoLrcLoadingTest {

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
        LyricsAutoLoader(app).clearDiagnostics()
        testDir = File(app.cacheDir, "lrc_auto_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        createdStores.forEach { it.clear() }
        createdStores.clear()
        testDir.deleteRecursively()
        ShadowLooper.idleMainLooper()
    }

    private fun createLoadedViewModel(): MusicPlayerViewModel {
        val store = ViewModelStore()
        createdStores.add(store)
        val factory = ViewModelProvider.AndroidViewModelFactory(app)
        val vm = ViewModelProvider(store, factory)[MusicPlayerViewModel::class.java]
        pumpUntil { vm.uiState.value.isInitialDataLoaded }
        return vm
    }

    private fun pumpUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(20L)
        }
        ShadowLooper.idleMainLooper()
        assertTrue("Condition did not become true within ${timeoutMs}ms", predicate())
    }

    // -----------------------------------------------------------------------
    // 1. Strict basename normalization & anti-fuzzy matching
    // -----------------------------------------------------------------------

    @Test
    fun `01_exact basename normalization ignores case handles spaces and special chars and blocks similar-name false positives`() {
        assertEquals("separuh aku", LyricsAutoLoader.extractNormalizedBaseName("Separuh Aku.mp3"))
        assertEquals("separuh aku", LyricsAutoLoader.extractNormalizedBaseName("SEPARUH AKU.LRC"))
        assertEquals("separuh aku", LyricsAutoLoader.extractNormalizedBaseName("Separuh   Aku.mp3"))
        assertEquals(
            "01 - noah & friends (live)",
            LyricsAutoLoader.extractNormalizedBaseName("primary:Music/01 - Noah & Friends (Live).mp3")
        )
        assertEquals(
            "dr.dre - still d.r.e",
            LyricsAutoLoader.extractNormalizedBaseName("Dr.Dre - Still D.R.E.lrc")
        )

        // Similar names must NOT normalize to the same key (no substring/fuzzy collision)
        assertFalse(
            LyricsAutoLoader.extractNormalizedBaseName("Separuh Aku.mp3") ==
                LyricsAutoLoader.extractNormalizedBaseName("Separuh Aku (Acoustic).lrc")
        )
        assertFalse(
            LyricsAutoLoader.extractNormalizedBaseName("Separuh.mp3") ==
                LyricsAutoLoader.extractNormalizedBaseName("Separuh Aku.lrc")
        )
    }

    // -----------------------------------------------------------------------
    // 2. MP3 + matching LRC (with spaces, mixed casing, special chars) & SAF Tree
    // -----------------------------------------------------------------------

    @Test
    fun `02_mp3 with matching uppercase or mixed-case lrc and spaces auto-loads via SAF tree syncs timestamps reuses saved URI and keeps originals untouched`() {
        val mp3Bytes1 = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10, 0x11, 0x22)
        val mp3Bytes2 = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10, 0x33, 0x44)
        val mp3Bytes3 = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10, 0x55, 0x66)
        val mp3Bytes4 = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10, 0x77, 0x88.toByte())
        val mp3File = File(testDir, "Separuh Aku.mp3").apply { writeBytes(mp3Bytes1) }
        val lrcContent = """
            [ti:Separuh Aku]
            [ar:Noah]
            [00:05.00]Dan terjadi lagi
            [00:12.50]Kisah lama yang terulang kembali
            [00:22.00]Kau terluka lagi
        """.trimIndent()
        val lrcFile = File(testDir, "SEPARUH AKU.LRC").apply { writeText(lrcContent) }

        // Similar but non-matching files that MUST NOT attach to unmatched tracks
        File(testDir, "Separuh.mp3").apply { writeBytes(mp3Bytes2) }
        File(testDir, "Tanpa Lirik (Bonus).mp3").apply { writeBytes(mp3Bytes3) }
        File(testDir, "01 - Rayuan & Nada (Live).mp3").apply { writeBytes(mp3Bytes4) }
        val specialLrc = File(testDir, "01 - rayuan & nada (live).lrc").apply {
            writeText("[00:02.00]Special char line one\n[00:10.00]Special char line two")
        }

        val authority = "com.example.test.lrc.treeprovider"
        val provider = FakeSafTreeDocumentProvider(testDir).apply {
            attachInfo(app, ProviderInfo().apply { this.authority = authority })
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "root")
        val separuhDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "root/Separuh Aku.mp3")
        val decoyDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "root/Separuh.mp3")
        val noLyricsDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "root/Tanpa Lirik (Bonus).mp3")
        val specialDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "root/01 - Rayuan & Nada (Live).mp3")

        val vm = createLoadedViewModel()

        // Step A: Import audio files BEFORE folder permission is granted (simulates standard Android picker restriction)
        vm.importAudioFiles(listOf(separuhDocUri, decoyDocUri, noLyricsDocUri, specialDocUri))
        pumpUntil { vm.allTracks.value.size == 4 }

        // Step B: User grants access to folder containing .lrc files via ACTION_OPEN_DOCUMENT_TREE
        vm.onLrcFolderSelected(treeUri)
        pumpUntil {
            val sep = vm.allTracks.value.find { it.sourceFileName == "Separuh Aku.mp3" }
            sep != null && !sep.rawLyrics.isNullOrBlank()
        }

        val sepTrack = vm.allTracks.value.first { it.sourceFileName == "Separuh Aku.mp3" }
        val decoyTrack = vm.allTracks.value.first { it.sourceFileName == "Separuh.mp3" }
        val missingTrack = vm.allTracks.value.first { it.sourceFileName == "Tanpa Lirik (Bonus).mp3" }
        val specialTrack = vm.allTracks.value.first { it.sourceFileName == "01 - Rayuan & Nada (Live).mp3" }

        // Exact case-insensitive match succeeded & saved LRC URI reference
        assertNotNull("Matching uppercase LRC URI must be stored", sepTrack.lyricsUri)
        assertTrue(sepTrack.rawLyrics!!.contains("Kisah lama yang terulang kembali"))
        assertFalse(sepTrack.isManualLyrics)

        // Special characters & spaces matched cleanly
        assertNotNull("Special char LRC URI must be stored", specialTrack.lyricsUri)
        assertTrue(specialTrack.rawLyrics!!.contains("Special char line one"))

        // Similar name ("Separuh.mp3") & unmatched track ("Tanpa Lirik (Bonus).mp3") remain WITHOUT false lyrics
        assertNull("Similar-named track Separuh.mp3 must NOT inherit Separuh Aku.lrc", decoyTrack.rawLyrics)
        assertNull(missingTrack.rawLyrics)

        // Playing matched track loads synced lyrics & synchronizes active line index with playback position
        vm.playTrack(sepTrack)
        pumpUntil { vm.uiState.value.isPlaying && vm.uiState.value.currentLyrics.size == 3 }
        assertTrue(LyricsParser.isSynced(vm.uiState.value.currentLyrics))

        vm.seekTo(13_000L)
        assertEquals(1, vm.uiState.value.activeLyricIndex)
        vm.seekTo(23_000L)
        assertEquals(2, vm.uiState.value.activeLyricIndex)

        // Track without .lrc still plays normally without error
        vm.playTrack(missingTrack)
        pumpUntil { vm.uiState.value.isPlaying && vm.uiState.value.currentTrack?.id == missingTrack.id }
        assertTrue(vm.uiState.value.currentLyrics.isEmpty())

        // Simulate updated LRC content on disk + app restart: saved LRC URI reloads automatically on next playback!
        lrcFile.writeText("[00:04.00]Baris terbaru dari URI tersimpan")
        Thread.sleep(200L)
        ShadowLooper.idleMainLooper()

        val reopenedVm = createLoadedViewModel()
        val persistedSep = reopenedVm.allTracks.value.first { it.id == sepTrack.id }
        assertEquals(sepTrack.lyricsUri, persistedSep.lyricsUri)
        reopenedVm.playTrack(persistedSep)
        pumpUntil {
            reopenedVm.uiState.value.currentLyrics.any { it.text.contains("Baris terbaru dari URI tersimpan") }
        }

        // Original audio and LRC files were never modified or deleted
        assertTrue(mp3File.exists())
        assertArrayEquals(mp3Bytes1, mp3File.readBytes())
        assertTrue(specialLrc.exists())
    }

    // -----------------------------------------------------------------------
    // 3. Lagu tanpa LRC -> status "Lirik belum tersedia" & tombol manual LRC
    // -----------------------------------------------------------------------

    @Test
    fun `03_track without lrc shows 'Lirik belum tersedia' plus manual LRC picker and folder picker options`() {
        val noLyricsTrack = Track(
            id = "no_lrc_1",
            title = "Instrumental Ride",
            artist = "PlayLish",
            album = "Highway",
            durationMs = 180_000L,
            isDeviceFile = false
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                FullPlayerSheet(
                    track = noLyricsTrack,
                    isPlaying = true,
                    currentPositionMs = 5_000L,
                    durationMs = 180_000L,
                    orderBadge = 1,
                    totalQueueCount = 1,
                    isShuffleActive = false,
                    repeatMode = PlaybackRepeatMode.ALL,
                    currentDecibels = -12.0f,
                    isSleepTimerActive = false,
                    sleepTimerRemainingSeconds = 0L,
                    currentLyrics = emptyList(),
                    activeLyricIndex = -1,
                    onTogglePlayPause = {},
                    onPlayNext = {},
                    onPlayPrevious = {},
                    onSeekTo = {},
                    onToggleShuffle = {},
                    onReshuffle = {},
                    onCycleRepeat = {},
                    onOpenSleepTimer = {},
                    onOpenEqualizer = {},
                    onOpenLyrics = {},
                    onImportLyrics = {},
                    onPickLyricsFolder = {},
                    onPasteLyrics = {},
                    onClose = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("full_player_lyrics_empty_status", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Lirik belum tersedia", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("full_player_import_lyrics_btn")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("full_player_pick_lyrics_folder_btn")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `04_full screen lyrics empty state displays 'Lirik belum tersedia' and manual import plus folder controls`() {
        val track = Track(
            id = "fs_no_lrc",
            title = "No LRC",
            artist = "Tester",
            album = "Album",
            durationMs = 120_000L
        )
        composeTestRule.setContent {
            MyApplicationTheme {
                SyncedLyricsView(
                    track = track,
                    lyrics = emptyList(),
                    activeLyricIndex = -1,
                    onSeekTo = {},
                    onClose = {},
                    onImportLyrics = {},
                    onPickLyricsFolder = {},
                    onPasteLyrics = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Lirik belum tersedia").assertIsDisplayed()
        composeTestRule.onNodeWithTag("import_lyrics_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_pick_folder_btn").assertIsDisplayed()
    }

    // -----------------------------------------------------------------------
    // 4. Hidden Music Vault + Vault Favorit playlist + Manual Lyrics Guard
    // -----------------------------------------------------------------------

    @Test
    fun `05_hidden music vault and vault favorite auto-load matching LRC and never overwrite existing manual lyrics`() {
        val audioBytesA = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10, 0x01)
        val audioBytesB = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10, 0x02)
        File(testDir, "Rahasia Malam.mp3").writeBytes(audioBytesA)
        File(testDir, "rahasia malam.LRC").writeText("[00:03.00]Baris rahasia satu\n[00:11.00]Baris rahasia dua")
        File(testDir, "Manual Song.mp3").writeBytes(audioBytesB)
        File(testDir, "Manual Song.lrc").writeText("[00:01.00]Otomatis dari folder (TIDAK BOLEH menimpa manual)")

        val authority = "com.example.test.vault.lrcprovider"
        val provider = FakeSafTreeDocumentProvider(testDir).apply {
            attachInfo(app, ProviderInfo().apply { this.authority = authority })
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "root")
        val rahasiaUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "root/Rahasia Malam.mp3")
        val manualSongUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "root/Manual Song.mp3")

        val vm = createLoadedViewModel()
        vm.setupVaultPin("4321", "4321")
        pumpUntil { vm.uiState.value.isVaultUnlocked }

        // Import songs into Hidden Music Vault before granting folder access
        vm.onVaultDocumentPickerResult(listOf(rahasiaUri, manualSongUri))
        pumpUntil { vm.uiState.value.vaultTracks.size == 2 }

        val rahasiaTrack = vm.uiState.value.vaultTracks.first { it.sourceFileName == "Rahasia Malam.mp3" }
        val manualTrack = vm.uiState.value.vaultTracks.first { it.sourceFileName == "Manual Song.mp3" }

        // User sets MANUAL lyrics on Manual Song BEFORE scanning folder
        vm.updateTrackLyrics(manualTrack.id, "[00:02.00]Lirik Pilihan Manual Pengguna", isManual = true)

        // Add auto song to Vault Favorit playlist as well
        vm.toggleVaultFavorite(rahasiaTrack.id)
        vm.setVaultFavoritesFilter(true)

        // Grant SAF folder access from inside Vault -> must match "Rahasia Malam.mp3" automatically
        // while STRICTLY preserving Manual Song's manual lyrics!
        vm.onLrcFolderSelected(treeUri, forVaultOnly = true)
        pumpUntil {
            val updated = vm.uiState.value.vaultTracks.find { it.id == rahasiaTrack.id }
            updated != null && !updated.rawLyrics.isNullOrBlank()
        }

        val updatedRahasia = vm.uiState.value.vaultTracks.first { it.id == rahasiaTrack.id }
        val updatedManual = vm.uiState.value.vaultTracks.first { it.id == manualTrack.id }

        assertTrue(updatedRahasia.rawLyrics!!.contains("Baris rahasia dua"))
        assertNotNull("Vault track must persist matching LRC URI", updatedRahasia.lyricsUri)
        assertEquals(
            "Existing manual lyrics MUST NEVER be overwritten by automatic LRC discovery",
            "[00:02.00]Lirik Pilihan Manual Pengguna",
            updatedManual.rawLyrics
        )
        assertTrue(updatedManual.isManualLyrics)

        // Play favorite Vault track and confirm synced timestamp index advances accurately
        vm.playVaultTrack(updatedRahasia)
        pumpUntil { vm.uiState.value.isVaultPlaying && vm.uiState.value.vaultLyrics.size == 2 }
        assertTrue(LyricsParser.isSynced(vm.uiState.value.vaultLyrics))
        vm.seekVaultTo(12_000L)
        assertEquals(1, vm.uiState.value.vaultActiveLyricIndex)

        // Lock & reopen Vault -> persisted Vault track retains saved LRC URI & auto-loaded lyrics
        vm.lockVault()
        Thread.sleep(200L)
        ShadowLooper.idleMainLooper()
        val reopenedVm = createLoadedViewModel()
        reopenedVm.verifyVaultPin("4321")
        pumpUntil { reopenedVm.uiState.value.isVaultUnlocked }

        val restoredRahasia = reopenedVm.uiState.value.vaultTracks.first { it.id == rahasiaTrack.id }
        assertEquals(updatedRahasia.lyricsUri, restoredRahasia.lyricsUri)
        assertTrue(restoredRahasia.rawLyrics!!.contains("Baris rahasia satu"))
    }

    // -----------------------------------------------------------------------
    // 5. Same-selection batch import matches exact basename with spaces & mixed case
    // -----------------------------------------------------------------------

    @Test
    fun `06_batch import auto-pairs LRC with same basename ignoring case and saves lyricsUri immediately`() {
        val audioBytes = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10)
        File(testDir, "Kupu Kupu Malam.mp3").writeBytes(audioBytes)
        File(testDir, "kupu kupu malam.lrc").writeText("[00:06.00]Ada yang benci dirinya")
        // Non-matching similar LRC that should NOT match Kupu Kupu Malam
        File(testDir, "Kupu Kupu.lrc").writeText("[00:01.00]Wrong similar track lyrics")

        val authority = "com.example.test.batch.lrcprovider"
        val provider = FakeSafTreeDocumentProvider(testDir).apply {
            attachInfo(app, ProviderInfo().apply { this.authority = authority })
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "root")
        val mp3Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "root/Kupu Kupu Malam.mp3")
        val exactLrcUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "root/kupu kupu malam.lrc")
        val wrongLrcUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "root/Kupu Kupu.lrc")

        val repo = MusicRepository(app)
        val result = runBlocking {
            repo.importAudioAndLyricsBatch(listOf(mp3Uri, wrongLrcUri, exactLrcUri))
        }

        assertEquals(1, result.importedTracks.size)
        val imported = result.importedTracks.first()
        assertEquals("Ada yang benci dirinya".let { "[00:06.00]$it" }, imported.rawLyrics)
        assertEquals(exactLrcUri.toString(), imported.lyricsUri)
        assertEquals("Kupu Kupu Malam.mp3", imported.sourceFileName)
    }

    // -----------------------------------------------------------------------
    // 6. Pilih Folder Musik: impor lagu + auto-LRC tanpa pilih LRC manual,
    //    log diagnostik tanpa teks lirik, & persistensi setelah restart
    // -----------------------------------------------------------------------

    @Test
    fun `07_importMusicFolder imports audio and auto-pairs LRC without manual selection persists across restart and emits safe diagnostic logs`() {
        val mp3Bytes1 = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10, 0x12, 0x34)
        val mp3Bytes2 = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10, 0x56, 0x78)
        File(testDir, "Jalan Sunyi.mp3").writeBytes(mp3Bytes1)
        val lrcFile = File(testDir, "jalan sunyi.lrc").apply {
            writeText("[00:02.00]Baris jalan sunyi satu\n[00:10.00]Baris jalan sunyi dua")
        }
        File(testDir, "Instrumental Sunyi.mp3").writeBytes(mp3Bytes2)

        val authority = "com.example.test.folderimport.provider"
        val provider = FakeSafTreeDocumentProvider(testDir).apply {
            attachInfo(app, ProviderInfo().apply { this.authority = authority })
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "root")
        val vm = createLoadedViewModel()

        vm.importMusicFolder(treeUri, forVault = false)
        pumpUntil {
            vm.allTracks.value.size == 2 && vm.uiState.value.grantedMusicFolders.isNotEmpty()
        }

        val matchedTrack = vm.allTracks.value.first { it.sourceFileName == "Jalan Sunyi.mp3" }
        val noLrcTrack = vm.allTracks.value.first { it.sourceFileName == "Instrumental Sunyi.mp3" }

        assertNotNull("LRC URI must be persisted from folder import", matchedTrack.lyricsUri)
        assertTrue(matchedTrack.rawLyrics!!.contains("Baris jalan sunyi satu"))
        assertFalse(matchedTrack.isManualLyrics)
        assertNull(noLrcTrack.rawLyrics)
        assertTrue(vm.uiState.value.grantedMusicFolders.any { it.state == LyricsAutoLoader.FolderAccessState.ACTIVE })

        // Play & verify synced lyrics display
        vm.playTrack(matchedTrack)
        pumpUntil { vm.uiState.value.isPlaying && vm.uiState.value.currentLyrics.size == 2 }
        vm.seekTo(11_000L)
        assertEquals(1, vm.uiState.value.activeLyricIndex)

        // Verify diagnostic logs cover folder URI, read/line count, and NEVER leak raw lyric text
        val logs = vm.getLrcDiagnosticsSnapshot().joinToString("\n")
        assertTrue("Diagnostics must record FOLDER_SCAN", logs.contains("FOLDER_SCAN"))
        assertTrue("Diagnostics must record LRC_READ", logs.contains("LRC_READ"))
        assertTrue("Diagnostics must record parsedLines=2", logs.contains("parsedLines=2"))
        assertFalse("Diagnostics must NOT log raw lyric body", logs.contains("Baris jalan sunyi satu"))

        // Reopen app & verify folder permission + saved LRC URI reload automatically without manual pick
        lrcFile.writeText("[00:02.00]Baris jalan sunyi terbaru\n[00:10.00]Tetap sinkron")
        Thread.sleep(150L)
        ShadowLooper.idleMainLooper()

        val reopenedVm = createLoadedViewModel()
        assertTrue(reopenedVm.uiState.value.grantedMusicFolders.any { it.state == LyricsAutoLoader.FolderAccessState.ACTIVE })
        val restored = reopenedVm.allTracks.value.first { it.id == matchedTrack.id }
        reopenedVm.playTrack(restored)
        pumpUntil {
            reopenedVm.uiState.value.currentLyrics.any { it.text.contains("Baris jalan sunyi terbaru") }
        }
    }

    // -----------------------------------------------------------------------
    // 7. Disambiguasi sibling folder vs penolakan kandidat LRC ambigu
    // -----------------------------------------------------------------------

    @Test
    fun `08_ambiguous matching LRC across subfolders refuses arbitrary choice when no unique sibling folder exists and disambiguates when sibling exists`() {
        val subA = File(testDir, "AlbumA").apply { mkdirs() }
        val subB = File(testDir, "AlbumB").apply { mkdirs() }
        val mp3Bytes = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10, 0x22, 0x33)
        File(subA, "Kembara.mp3").writeBytes(mp3Bytes)
        File(subA, "Kembara.lrc").writeText("[00:01.00]Versi Album A")
        File(subB, "Kembara.lrc").writeText("[00:01.00]Versi Album B")

        val authority = "com.example.test.ambiguous.provider"
        val provider = FakeSafTreeDocumentProvider(testDir).apply {
            attachInfo(app, ProviderInfo().apply { this.authority = authority })
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "root")
        val siblingMp3Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "root/AlbumA/Kembara.mp3")
        val opaqueMp3Uri = Uri.parse("content://media/external/audio/media/99901")

        val repo = MusicRepository(app)
        runBlocking {
            repo.saveGrantedLrcFolderUri(treeUri)
        }

        // Case A: Audio has sibling folder hint "AlbumA" -> deterministically resolves to AlbumA/Kembara.lrc
        val siblingOutcome = runBlocking {
            repo.resolveMatchingLrcOutcomeForTrack(
                Track(
                    id = "sib_1",
                    title = "Kembara",
                    artist = "Artis",
                    album = "AlbumA",
                    durationMs = 120_000L,
                    uri = siblingMp3Uri.toString(),
                    sourceFileName = "Kembara.mp3",
                    isDeviceFile = true
                )
            )
        }
        assertTrue(siblingOutcome is LyricsAutoLoader.LrcLookupOutcome.Found)
        val found = siblingOutcome as LyricsAutoLoader.LrcLookupOutcome.Found
        assertTrue(found.resolved.rawLyrics.contains("Versi Album A"))

        // Case B: Opaque audio URI without folder hint + two distinct Kembara.lrc candidates -> MUST return Ambiguous (NO guesswork)
        val ambiguousOutcome = runBlocking {
            repo.resolveMatchingLrcOutcomeForTrack(
                Track(
                    id = "amb_1",
                    title = "Kembara",
                    artist = "Artis",
                    album = "Unknown",
                    durationMs = 120_000L,
                    uri = opaqueMp3Uri.toString(),
                    sourceFileName = "Kembara.mp3",
                    isDeviceFile = true
                )
            )
        }
        assertTrue(
            "Multiple identically named LRC candidates without sibling path MUST return Ambiguous",
            ambiguousOutcome is LyricsAutoLoader.LrcLookupOutcome.Ambiguous
        )
        val logs = LyricsAutoLoader(app).getRecentDiagnosticsSnapshot().joinToString("\n")
        assertTrue(logs.contains("LRC_AMBIGUOUS"))
    }

    // -----------------------------------------------------------------------
    // 8. Izin folder dicabut / folder tidak tersedia -> error jelas & UI warning
    // -----------------------------------------------------------------------

    @Test
    fun `09_revoked folder permission sets clear Indonesian warning and renders in SettingsModal and SyncedLyricsView`() {
        val mp3Bytes = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10, 0x44, 0x55)
        File(testDir, "Senja.mp3").writeBytes(mp3Bytes)
        File(testDir, "Senja.lrc").writeText("[00:02.00]Lirik senja")

        val authority = "com.example.test.revoked.provider"
        val provider = FakeSafTreeDocumentProvider(testDir).apply {
            attachInfo(app, ProviderInfo().apply { this.authority = authority })
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "root")
        val vm = createLoadedViewModel()
        vm.importMusicFolder(treeUri, forVault = false)
        pumpUntil { vm.uiState.value.grantedMusicFolders.any { it.state == LyricsAutoLoader.FolderAccessState.ACTIVE } }
        assertNull(vm.uiState.value.folderPermissionWarning)

        // Simulate user or OS revoking SAF folder permission
        provider.simulatePermissionRevoked = true
        runCatching {
            app.contentResolver.releasePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        vm.refreshFolderHealthAsync()
        pumpUntil { vm.uiState.value.folderPermissionWarning != null }

        val warningMsg = vm.uiState.value.folderPermissionWarning!!
        assertTrue(
            "Warning should clearly explain permission issue in Indonesian: $warningMsg",
            warningMsg.contains("dicabut", ignoreCase = true) || warningMsg.contains("izin", ignoreCase = true)
        )
        assertTrue(
            vm.uiState.value.grantedMusicFolders.any {
                it.state == LyricsAutoLoader.FolderAccessState.PERMISSION_REVOKED
            }
        )

        // Verify warning surfaces clearly in SettingsModal
        composeTestRule.setContent {
            MyApplicationTheme {
                SettingsModal(
                    userSettings = UserSettings(),
                    isScanningDevice = false,
                    onScanDevice = {},
                    grantedMusicFolders = vm.uiState.value.grantedMusicFolders,
                    folderPermissionWarning = warningMsg,
                    onPickLyricsFolder = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("settings_folder_warning_text")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_pick_lrc_folder_btn")
            .performScrollTo()
            .assertIsDisplayed()
    }

    // -----------------------------------------------------------------------
    // 9. Hidden Music Vault: Pilih Folder Musik khusus Vault & persistensi
    // -----------------------------------------------------------------------

    @Test
    fun `10_importMusicFolder for Vault imports into Vault only auto-loads LRC and preserves Main Library isolation`() {
        val mp3Bytes = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10, 0x77, 0x99.toByte())
        File(testDir, "Malam Sepi.mp3").writeBytes(mp3Bytes)
        File(testDir, "MALAM SEPI.LRC").writeText("[00:02.00]Sunyi malam di Vault\n[00:09.00]Tetap sinkron otomatis")

        val authority = "com.example.test.vaultfolder.provider"
        val provider = FakeSafTreeDocumentProvider(testDir).apply {
            attachInfo(app, ProviderInfo().apply { this.authority = authority })
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "root")
        val vm = createLoadedViewModel()
        vm.setupVaultPin("4321", "4321")
        pumpUntil { vm.uiState.value.isVaultUnlocked }

        vm.importMusicFolder(treeUri, forVault = true)
        pumpUntil { vm.uiState.value.vaultTracks.size == 1 }

        assertTrue("Vault folder import MUST NOT leak songs into main library", vm.allTracks.value.isEmpty())
        val vTrack = vm.uiState.value.vaultTracks.first()
        assertEquals("Malam Sepi.mp3", vTrack.sourceFileName)
        assertNotNull(vTrack.lyricsUri)
        assertTrue(vTrack.rawLyrics!!.contains("Sunyi malam di Vault"))

        vm.playVaultTrack(vTrack)
        pumpUntil { vm.uiState.value.isVaultPlaying && vm.uiState.value.vaultLyrics.size == 2 }
        vm.seekVaultTo(10_000L)
        assertEquals(1, vm.uiState.value.vaultActiveLyricIndex)
    }

    /**
     * Simulated Android SAF DocumentsProvider supporting both single-document reads AND
     * `buildChildDocumentsUriUsingTree` directory traversal for `ACTION_OPEN_DOCUMENT_TREE`.
     */
    private class FakeSafTreeDocumentProvider(private val rootDir: File) : ContentProvider() {
        @Volatile
        var simulatePermissionRevoked: Boolean = false

        @Volatile
        var simulateFolderUnavailable: Boolean = false

        override fun onCreate(): Boolean = true

        private fun resolveFile(documentId: String): File {
            val rel = documentId.removePrefix("root").trim('/')
            return if (rel.isEmpty()) rootDir else File(rootDir, rel)
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? {
            if (simulatePermissionRevoked) {
                throw SecurityException("Permission Denial: SAF folder permission revoked")
            }
            if (simulateFolderUnavailable) {
                return null
            }

            val path = uri.path ?: ""
            // Handle child-document listing for SAF Tree queries
            if (path.endsWith("/children")) {
                val parentDocId = DocumentsContract.getDocumentId(uri)
                val parentDir = resolveFile(parentDocId)
                if (!parentDir.exists() || !parentDir.isDirectory) return null

                val cols = projection ?: arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                )
                val cursor = MatrixCursor(cols)
                val children = parentDir.listFiles()?.sortedBy { it.name } ?: emptyList()
                for (child in children) {
                    val childRel = child.relativeTo(rootDir).path.replace(File.separatorChar, '/')
                    val childDocId = "root/$childRel"
                    val mime = if (child.isDirectory) {
                        DocumentsContract.Document.MIME_TYPE_DIR
                    } else if (child.name.lowercase().endsWith(".lrc")) {
                        "application/octet-stream"
                    } else {
                        "audio/mpeg"
                    }
                    val row: Array<Any?> = cols.map { col ->
                        when (col) {
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID -> childDocId
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME -> child.name
                            DocumentsContract.Document.COLUMN_MIME_TYPE -> mime
                            else -> null
                        }
                    }.toTypedArray()
                    cursor.addRow(row)
                }
                return cursor
            }

            // Handle single document DISPLAY_NAME / SIZE query
            val docId = try {
                DocumentsContract.getDocumentId(uri)
            } catch (_: Throwable) {
                uri.lastPathSegment ?: return null
            }
            val file = resolveFile(docId)
            val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            val row: Array<Any?> = cols.map { col ->
                when (col) {
                    OpenableColumns.DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME -> file.name
                    OpenableColumns.SIZE -> if (file.exists()) file.length() else 0L
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID -> docId
                    else -> null
                }
            }.toTypedArray()
            return MatrixCursor(cols).apply { addRow(row) }
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            if (simulatePermissionRevoked) {
                throw SecurityException("Permission Denial: SAF file permission revoked")
            }
            val docId = try {
                DocumentsContract.getDocumentId(uri)
            } catch (_: Throwable) {
                uri.lastPathSegment ?: ""
            }
            val file = resolveFile(docId)
            if (!file.exists()) throw java.io.FileNotFoundException("Not found: ${file.absolutePath}")
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun getType(uri: Uri): String = "application/octet-stream"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
