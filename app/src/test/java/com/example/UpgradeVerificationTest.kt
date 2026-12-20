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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.audio.SleepTimerFadeController
import com.example.data.lyrics.LyricsAutoLoader
import com.example.data.model.LyricsParser
import com.example.data.model.Track
import com.example.data.model.TrackSortOption
import com.example.data.model.UserSettings
import com.example.data.model.sortTracksList
import com.example.data.preferences.SettingsDataStore
import com.example.ui.components.SleepTimerModal
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.MusicPlayerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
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
import java.io.FileNotFoundException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class UpgradeVerificationTest {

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
        testDir = File(app.cacheDir, "upgrade_test_${System.nanoTime()}").apply { mkdirs() }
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
        val factory = object : ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return MusicPlayerViewModel(app) as T
            }
        }
        return ViewModelProvider(store, factory)[MusicPlayerViewModel::class.java]
    }

    private fun pumpUntil(timeoutMs: Long = 3500L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            if (predicate()) return
            Thread.sleep(20L)
        }
        ShadowLooper.idleMainLooper()
    }

    // ==================== PART A: AUTO-LRC AUDIT & DIAGNOSTICS ====================

    @Test
    fun `auto lrc parser supports 2-digit, 3-digit, metadata tags, BOM, and metadata-only empty result`() {
        val lrcContent = "\uFEFF" + """
            [ti:Senja di Kota]
            [ar:PlayLish Test]
            [al:Ride Album]
            [offset:0]
            [00:12.50]Baris pertama dua digit
            [00:12.500]Baris kedua tiga digit
            [01:05.25]Baris ketiga
        """.trimIndent()

        val parsed = LyricsParser.parse(lrcContent)
        assertEquals(3, parsed.size)
        assertTrue(LyricsParser.isSynced(parsed))
        assertEquals(12500L, parsed[0].timestampMs)
        assertEquals("Baris pertama dua digit", parsed[0].text)
        assertEquals(12500L, parsed[1].timestampMs)
        assertEquals("Baris kedua tiga digit", parsed[1].text)
        assertEquals(65250L, parsed[2].timestampMs)

        val metadataOnly = "[ti:Kosong]\n[ar:Tanpa Lirik]\n[length:03:00]"
        val emptyParsed = LyricsParser.parse(metadataOnly)
        assertEquals(0, emptyParsed.size)
        assertFalse(LyricsParser.isSynced(emptyParsed))
    }

    @Test
    fun `auto lrc distinguishes ReadFailed and EmptyParsed and records all diagnostic stages without lyric body`() {
        val authority = "com.example.upgrade.lrcprovider.${System.nanoTime()}"
        val secretLyricText = "RAHASIABARISLIRIK_JANGAN_MASUK_LOG"
        val unreadableLrcName = "Lagu Rusak.lrc"
        val metadataOnlyLrcName = "Hanya Meta.lrc"
        val validLrcName = "Lagu Valid.lrc"

        val validFile = File(testDir, validLrcName).apply {
            writeText("\uFEFF[00:12.50]$secretLyricText\n[00:20.500]Baris dua")
        }
        val metaOnlyFile = File(testDir, metadataOnlyLrcName).apply {
            writeText("[ti:Hanya Meta]\n[ar:Artis]")
        }

        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?
            ): Cursor {
                val cursor = MatrixCursor(
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE
                    )
                )
                if (uri.toString().endsWith("/children")) {
                    cursor.addRow(arrayOf("primary:Music/$validLrcName", validLrcName, "application/octet-stream"))
                    cursor.addRow(arrayOf("primary:Music/$metadataOnlyLrcName", metadataOnlyLrcName, "application/octet-stream"))
                    cursor.addRow(arrayOf("primary:Music/$unreadableLrcName", unreadableLrcName, "application/octet-stream"))
                }
                return cursor
            }

            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
                val s = Uri.decode(uri.toString())
                return when {
                    s.contains(validLrcName) -> ParcelFileDescriptor.open(validFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    s.contains(metadataOnlyLrcName) -> ParcelFileDescriptor.open(metaOnlyFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    s.contains(unreadableLrcName) -> throw FileNotFoundException("Simulasi file LRC tidak terbaca")
                    else -> throw FileNotFoundException("Unknown: $uri")
                }
            }

            override fun getType(uri: Uri): String = "application/octet-stream"
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        }
        val info = ProviderInfo().apply { this.authority = authority; exported = true }
        provider.attachInfo(app, info)
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "primary:Music")
        val loader = LyricsAutoLoader(app)
        loader.clearDiagnostics()

        // 1. Valid LRC: Found + all diagnostic stages + NO raw lyric text leaked
        val foundOutcome = loader.findMatchingLrcForAudioUriDetailed(
            audioUri = Uri.parse("content://$authority/document/primary%3AMusic%2FLagu%20Valid.mp3"),
            knownFileName = "Lagu Valid.mp3",
            persistedTreeUris = listOf(treeUri)
        )
        assertTrue(foundOutcome is LyricsAutoLoader.LrcLookupOutcome.Found)
        val found = foundOutcome as LyricsAutoLoader.LrcLookupOutcome.Found
        assertEquals(2, found.lineCount)
        assertTrue(found.isSynced)

        val logs = loader.getRecentDiagnosticsSnapshot()
        assertTrue(logs.any { it.contains("AUDIO_URI_RECEIVED") })
        assertTrue(logs.any { it.contains("AUDIO_FILENAME") })
        assertTrue(logs.any { it.contains("FOLDER_PERM_CHECK") })
        assertTrue(logs.any { it.contains("LRC_FOUND") })
        assertTrue(logs.any { it.contains("LRC_READ_SUCCESS") })
        assertTrue(logs.any { it.contains("LRC_PARSED") })
        assertFalse("Diagnostic log must NOT contain raw lyric text", logs.any { it.contains(secretLyricText) })

        // 2. Unreadable LRC -> ReadFailed (NOT confused with Found or NotFound)
        val readFailOutcome = loader.findMatchingLrcForAudioUriDetailed(
            audioUri = Uri.parse("content://$authority/document/primary%3AMusic%2FLagu%20Rusak.mp3"),
            knownFileName = "Lagu Rusak.mp3",
            persistedTreeUris = listOf(treeUri)
        )
        assertTrue(readFailOutcome is LyricsAutoLoader.LrcLookupOutcome.ReadFailed)

        // 3. Metadata-only LRC (0 parsed lines) -> EmptyParsed (NEVER reported as Found)
        val emptyOutcome = loader.findMatchingLrcForAudioUriDetailed(
            audioUri = Uri.parse("content://$authority/document/primary%3AMusic%2FHanya%20Meta.mp3"),
            knownFileName = "Hanya Meta.mp3",
            persistedTreeUris = listOf(treeUri)
        )
        assertTrue(emptyOutcome is LyricsAutoLoader.LrcLookupOutcome.EmptyParsed)

        // 4. Missing LRC -> NotFound
        val missingOutcome = loader.findMatchingLrcForAudioUriDetailed(
            audioUri = Uri.parse("content://$authority/document/primary%3AMusic%2FTidak%20Ada.mp3"),
            knownFileName = "Tidak Ada.mp3",
            persistedTreeUris = listOf(treeUri)
        )
        assertTrue(missingOutcome is LyricsAutoLoader.LrcLookupOutcome.NotFound)
    }

    @Test
    fun `manual importLyricsFromUri never claims success when parsed line count is 0`() {
        val metaOnlyFile = File(testDir, "only_meta.lrc").apply {
            writeText("[ti:Title Only]\n[ar:Artist Only]")
        }
        val vm = createViewModel()
        vm.importLyricsFromUri("track_1", Uri.fromFile(metaOnlyFile))
        pumpUntil { vm.uiState.value.importStatusMessage != null }
        val msg = vm.uiState.value.importStatusMessage ?: ""
        assertFalse("Must not report success for 0 parsed lines: $msg", msg.contains("Berhasil"))
        assertTrue(msg.contains("tidak berisi baris lirik", ignoreCase = true) || msg.contains("kosong", ignoreCase = true))
    }

    // ==================== PART B.2: FEATURE PARITY (SORTING & SELECT ALL) ====================

    @Test
    fun `sortTracksList supports A-Z, Z-A, newest, oldest, duration desc and asc identically`() {
        val tracks = listOf(
            Track(id = "t1", title = "Cahaya", artist = "A", album = "X", durationMs = 200_000L, addedAtEpochMs = 1000L),
            Track(id = "t2", title = "Angin", artist = "B", album = "X", durationMs = 300_000L, addedAtEpochMs = 3000L),
            Track(id = "t3", title = "Bintang", artist = "C", album = "X", durationMs = 100_000L, addedAtEpochMs = 2000L)
        )

        assertEquals(listOf("t2", "t3", "t1"), sortTracksList(tracks, TrackSortOption.TITLE_ASC).map { it.id })
        assertEquals(listOf("t1", "t3", "t2"), sortTracksList(tracks, TrackSortOption.TITLE_DESC).map { it.id })
        assertEquals(listOf("t2", "t3", "t1"), sortTracksList(tracks, TrackSortOption.DATE_NEWEST).map { it.id })
        assertEquals(listOf("t1", "t3", "t2"), sortTracksList(tracks, TrackSortOption.DATE_OLDEST).map { it.id })
        assertEquals(listOf("t2", "t1", "t3"), sortTracksList(tracks, TrackSortOption.DURATION_DESC).map { it.id })
        assertEquals(listOf("t3", "t1", "t2"), sortTracksList(tracks, TrackSortOption.DURATION_ASC).map { it.id })
    }

    @Test
    fun `normal mode and vault selection & sorting stay completely isolated`() = runBlocking {
        val vm = createViewModel()
        val mainA = Track(id = "m1", title = "Main A", artist = "A", album = "M", durationMs = 120_000L, isDeviceFile = false, addedAtEpochMs = 100L)
        val mainB = Track(id = "m2", title = "Main B", artist = "B", album = "M", durationMs = 240_000L, isDeviceFile = false, addedAtEpochMs = 200L)
        val vaultX = Track(id = "v1", title = "Vault X", artist = "X", album = "V", durationMs = 180_000L, isDeviceFile = false, addedAtEpochMs = 150L)
        val vaultY = Track(id = "v2", title = "Vault Y", artist = "Y", album = "V", durationMs = 90_000L, isDeviceFile = false, addedAtEpochMs = 250L)

        // Seed normal mode tracks & unlock Vault with separate tracks
        val repo = com.example.data.repository.MusicRepository(app)
        repo.saveTracks(listOf(mainA, mainB))
        vm.addTrackToVaultFromMainLibrary(vaultX) // no-op when locked; set up pin + unlock directly
        vm.setupVaultPin("1234", "1234")
        pumpUntil { vm.uiState.value.isVaultUnlocked }
        val vaultStorage = com.example.data.storage.VaultStorage(app)
        vaultStorage.saveVaultTracks(listOf(vaultX, vaultY))
        vm.lockVault()
        vm.verifyVaultPin("1234")
        pumpUntil { vm.uiState.value.vaultTracks.size == 2 }

        // Reload main library
        val mainList = vm.getFilteredTracks()
        vm.setVaultSortOption(TrackSortOption.DURATION_ASC)
        assertEquals(listOf("v2", "v1"), vm.getFilteredVaultTracks().map { it.id })
        assertEquals(TrackSortOption.DEFAULT, vm.uiState.value.trackSortOption)

        // Vault Select All / Deselect / Cancel
        vm.selectAllVisibleVaultTracks()
        assertEquals(setOf("v1", "v2"), vm.uiState.value.selectedVaultTrackIds)
        assertTrue(vm.uiState.value.isVaultSelectionMode)
        // Toggle off one item
        vm.toggleVaultTrackSelection("v1")
        assertEquals(setOf("v2"), vm.uiState.value.selectedVaultTrackIds)
        // Toggle all again -> selects remaining visible
        vm.selectAllVisibleVaultTracks()
        assertEquals(setOf("v1", "v2"), vm.uiState.value.selectedVaultTrackIds)
        // Toggle all when all selected -> deselects all
        vm.selectAllVisibleVaultTracks()
        assertTrue(vm.uiState.value.selectedVaultTrackIds.isEmpty())
        vm.clearVaultSelection()
        assertFalse(vm.uiState.value.isVaultSelectionMode)

        // Main selection stays completely isolated from Vault
        assertTrue(vm.uiState.value.selectedMainTrackIds.isEmpty())
        assertTrue(mainList.isEmpty() || vm.uiState.value.selectedMainTrackIds.isEmpty())
    }

    // ==================== PART B.3 & B.4: SLEEP TIMER & POSITION-BASED FADE-OUT ====================

    @Test
    fun `sleep timer fade-out options are strictly 5, 10, 15, 20, 25 seconds with no 60s`() = runBlocking {
        assertEquals(listOf(5, 10, 15, 20, 25), SleepTimerFadeController.VALID_FADE_DURATION_SECONDS)
        assertFalse(SleepTimerFadeController.VALID_FADE_DURATION_SECONDS.contains(60))
        assertFalse(SleepTimerFadeController.VALID_FADE_DURATION_SECONDS.contains(45))
        assertFalse(SleepTimerFadeController.VALID_FADE_DURATION_SECONDS.contains(30))

        // Legacy normalization
        assertEquals(25, SleepTimerFadeController.normalizeFadeDurationSeconds(60))
        assertEquals(25, SleepTimerFadeController.normalizeFadeDurationSeconds(45))
        assertEquals(25, SleepTimerFadeController.normalizeFadeDurationSeconds(30))
        assertEquals(5, SleepTimerFadeController.normalizeFadeDurationSeconds(1))
        assertEquals(15, SleepTimerFadeController.normalizeFadeDurationSeconds(15))

        // Persisted legacy value in DataStore is migrated/normalized safely
        val ds = SettingsDataStore(app)
        ds.updateSleepSettings(minutes = 15, finishSong = false, volumeFade = true, fadeDurationSec = 60)
        assertEquals(25, ds.userSettingsFlow.first().sleepFadeDurationSeconds)

        // SleepTimerModal UI renders 5..25 dtk and does NOT contain 60 Detik / 60 dtk
        composeTestRule.setContent {
            MyApplicationTheme {
                SleepTimerModal(
                    currentSettings = UserSettings(sleepFadeDurationSeconds = 60, sleepVolumeFade = true),
                    isTimerActive = false,
                    remainingSeconds = 0L,
                    currentDecibels = 0f,
                    onStartTimer = { _, _, _, _ -> },
                    onCancelTimer = {},
                    onUpdateHearingProtection = { _, _, _ -> },
                    onExtendTimer = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("fade_option_5s").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("fade_option_10s").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fade_option_15s").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fade_option_20s").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fade_option_25s").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fade_option_60s").assertDoesNotExist()
        composeTestRule.onNodeWithText("60 Detik").assertDoesNotExist()
        composeTestRule.onNodeWithText("60 dtk").assertDoesNotExist()
    }

    @Test
    fun `sleep timer position-based fade covers all 10 required scenarios`() {
        val vm = createViewModel()
        val trackA = Track(
            id = "s_track_a",
            title = "Fade Track A",
            artist = "Test",
            album = "Test",
            durationMs = 100_000L, // 100s
            isDeviceFile = false
        )
        val trackB = Track(
            id = "s_track_b",
            title = "Fade Track B",
            artist = "Test",
            album = "Test",
            durationMs = 120_000L, // 120s
            isDeviceFile = false
        )

        // Scenario 1: While timer countdown is running, volume stays normal (100%)
        vm.setUserVolume(100)
        vm.playTrack(trackA)
        vm.startSleepTimer(minutes = 1, finishCurrentSong = false, fadeVolume = true, fadeDurationSec = 20)
        assertEquals(100, vm.uiState.value.effectiveVolumePercent)
        assertFalse(vm.uiState.value.isSleepFadePending)

        // Scenario 2: Timer expires far from end (pos=10s, dur=100s, fade=20s -> fadeStart=80s)
        vm.seekTo(10_000L)
        vm.onSleepTimerCountdownExpired(finishCurrentSong = false, fadeVolume = true, fadeDurationSec = 20)
        val target = vm.getSleepFadeTargetForTesting()
        assertNotNull(target)
        assertEquals(80_000L, target?.fadeStartPositionMs)
        assertEquals(20_000L, target?.effectiveFadeDurationMs)
        assertEquals(0f, vm.uiState.value.sleepFadeProgress, 0.001f)
        assertFalse(vm.evaluateSleepFadeForPosition("s_track_a", isVault = false, positionMs = 50_000L))
        assertEquals(0f, vm.uiState.value.sleepFadeProgress, 0.001f)

        // Scenario 3: Timer expires with remaining < fadeDuration (pos=92s, dur=100s, fade=20s -> fadeStart=92s, eff=8s)
        vm.cancelSleepTimer()
        vm.playTrack(trackA)
        vm.seekTo(92_000L)
        vm.onSleepTimerCountdownExpired(finishCurrentSong = false, fadeVolume = true, fadeDurationSec = 20)
        val shortTarget = vm.getSleepFadeTargetForTesting()
        assertNotNull(shortTarget)
        assertEquals(92_000L, shortTarget?.fadeStartPositionMs)
        assertEquals(8_000L, shortTarget?.effectiveFadeDurationMs)

        // Scenario 4: Position-driven linear fade progress (0 -> 0.5 -> 1.0 stops playback)
        assertFalse(vm.evaluateSleepFadeForPosition("s_track_a", isVault = false, positionMs = 96_000L))
        assertEquals(0.5f, vm.uiState.value.sleepFadeProgress, 0.01f)
        assertTrue(vm.evaluateSleepFadeForPosition("s_track_a", isVault = false, positionMs = 100_000L))
        assertEquals(1.0f, vm.uiState.value.sleepFadeProgress, 0.01f)

        // Scenario 5: Seek before target restores normal volume; seek after target recomputes exact progress
        vm.seekTo(20_000L)
        vm.onSleepTimerCountdownExpired(finishCurrentSong = false, fadeVolume = true, fadeDurationSec = 20)
        vm.seekTo(90_000L) // halfway through [80s..100s]
        assertEquals(0.5f, vm.uiState.value.sleepFadeProgress, 0.01f)
        vm.seekTo(60_000L) // before 80s target
        assertEquals(0.0f, vm.uiState.value.sleepFadeProgress, 0.001f)

        // Scenario 6: Switching to next track cancels previous track's fade target (never leaks!)
        vm.playTrack(trackB)
        assertNull(vm.getSleepFadeTargetForTesting())
        assertFalse(vm.uiState.value.isSleepFadePending)
        assertEquals(0f, vm.uiState.value.sleepFadeProgress, 0.001f)

        // Scenario 7: Cancel timer clears target & restores multiplier
        vm.onSleepTimerCountdownExpired(finishCurrentSong = false, fadeVolume = true, fadeDurationSec = 15)
        assertNotNull(vm.getSleepFadeTargetForTesting())
        vm.cancelSleepTimer()
        assertNull(vm.getSleepFadeTargetForTesting())
        assertFalse(vm.uiState.value.isSleepTimerActive)

        // Scenario 8: Restart timer cleanly resets previous fade state
        vm.onSleepTimerCountdownExpired(finishCurrentSong = false, fadeVolume = true, fadeDurationSec = 10)
        assertNotNull(vm.getSleepFadeTargetForTesting())
        vm.startSleepTimer(minutes = 2, finishCurrentSong = false, fadeVolume = true, fadeDurationSec = 5)
        assertNull(vm.getSleepFadeTargetForTesting())
        assertTrue(vm.uiState.value.isSleepTimerActive)
        assertEquals(120L, vm.uiState.value.sleepTimerRemainingSeconds)

        // Scenario 9: Stop Immediately vs Stop After Current Song (without fade)
        vm.onSleepTimerCountdownExpired(finishCurrentSong = false, fadeVolume = false, fadeDurationSec = 15)
        assertFalse(vm.uiState.value.isSleepTimerActive)
        assertFalse(vm.uiState.value.isPlaying)

        vm.playTrack(trackA)
        vm.onSleepTimerCountdownExpired(finishCurrentSong = true, fadeVolume = false, fadeDurationSec = 15)
        assertTrue(vm.uiState.value.isWaitingForTrackEndToSleep)
        assertFalse(vm.uiState.value.isSleepFadePending)

        // Scenario 10: Track ID mismatch in Vault/Normal isolation never attenuates another track
        val mismatchEval = SleepTimerFadeController.evaluate(
            target = SleepTimerFadeController.SleepFadeTarget("s_track_a", isVault = false, 80_000L, 20_000L, 1.0f),
            currentTrackId = "s_track_b",
            isVault = false,
            currentPositionMs = 95_000L
        )
        assertEquals(1.0f, mismatchEval.multiplier, 0.0001f)
        assertFalse(mismatchEval.shouldStop)

        val vaultMismatchEval = SleepTimerFadeController.evaluate(
            target = SleepTimerFadeController.SleepFadeTarget("s_track_a", isVault = true, 80_000L, 20_000L, 1.0f),
            currentTrackId = "s_track_a",
            isVault = false,
            currentPositionMs = 95_000L
        )
        assertEquals(1.0f, vaultMismatchEval.multiplier, 0.0001f)
        assertFalse(vaultMismatchEval.shouldStop)

        vm.cancelSleepTimer()
    }

    // ==================== PART B.1: OFFICIAL LOGO RESOURCES ====================

    @Test
    fun `official uploaded logo resources exist across drawable and all mipmap densities`() {
        val requiredFiles = listOf(
            "src/main/res/drawable-nodpi/ic_playlish_symbol_bitmap.png",
            "src/main/res/drawable/ic_playlish_ride_logo.png",
            "src/main/res/mipmap-mdpi/ic_launcher.png",
            "src/main/res/mipmap-mdpi/ic_launcher_round.png",
            "src/main/res/mipmap-hdpi/ic_launcher.png",
            "src/main/res/mipmap-hdpi/ic_launcher_round.png",
            "src/main/res/mipmap-xhdpi/ic_launcher.png",
            "src/main/res/mipmap-xhdpi/ic_launcher_round.png",
            "src/main/res/mipmap-xxhdpi/ic_launcher.png",
            "src/main/res/mipmap-xxhdpi/ic_launcher_round.png",
            "src/main/res/mipmap-xxxhdpi/ic_launcher.png",
            "src/main/res/mipmap-xxxhdpi/ic_launcher_round.png"
        )
        for (relPath in requiredFiles) {
            val f = File(relPath)
            assertTrue("Missing logo asset: $relPath", f.exists() && f.length() > 100L)
        }
        val resId = app.resources.getIdentifier("ic_playlish_symbol_bitmap", "drawable", app.packageName)
        assertTrue("ic_playlish_symbol_bitmap drawable must resolve", resId != 0)
    }
}
