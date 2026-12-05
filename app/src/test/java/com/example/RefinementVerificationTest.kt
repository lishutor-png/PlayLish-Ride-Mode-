package com.example

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AudioProfileMode
import com.example.data.model.LyricsParser
import com.example.data.model.Track
import com.example.ui.components.FullPlayerSheet
import com.example.ui.components.PlayLishBrandLogo
import com.example.ui.components.PlayLishLogoVariant
import com.example.ui.components.SyncedLyricsView
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.MusicPlayerViewModel
import com.example.ui.viewmodel.PlaybackRepeatMode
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class RefinementVerificationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var app: Application
    private val createdStores = mutableListOf<ViewModelStore>()

    private val sameSongLrc = """
        [00:02.00]Baris pertama lagu uji coba
        [00:08.50]Melaju kencang di lintasan malam
        [00:15.00]Suara jernih menemani perjalanan
        [00:24.00]Baris keempat tetap terbaca utuh tanpa terpotong sama sekali
    """.trimIndent()

    private val plainTextLyrics = """
        Baris satu tanpa penanda waktu
        Baris dua juga teks biasa
        Baris tiga tetap statis dan bersih
    """.trimIndent()

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        File(app.filesDir, "vault_private").deleteRecursively()
        File(app.filesDir, "saved_tracks.json").delete()
        File(app.filesDir, "saved_playlists.json").delete()
        File(app.filesDir, "playback_state.json").delete()
    }

    @After
    fun tearDown() {
        createdStores.forEach { it.clear() }
        createdStores.clear()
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

    @Test
    fun `01_same song lyrics work identically on Main Player and Hidden Music Vault with persistence and ON_STOP guard`() {
        val authority = "com.example.test.refinement.provider"
        val songFile = File(app.cacheDir, "shared_ride_anthem.mp3").apply {
            writeBytes(byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10, 0x11, 0x22, 0x33, 0x44))
        }
        val lrcFile = File(app.cacheDir, "shared_ride_anthem.lrc").apply {
            writeText(sameSongLrc)
        }
        val provider = MultiFileDocumentProvider(
            files = mapOf(
                "shared_ride_anthem.mp3" to (songFile to "audio/mpeg"),
                "shared_ride_anthem.lrc" to (lrcFile to "text/plain")
            )
        ).apply {
            attachInfo(app, android.content.pm.ProviderInfo().apply { this.authority = authority })
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val audioUri = Uri.parse("content://$authority/document/shared_ride_anthem.mp3")
        val lrcUri = Uri.parse("content://$authority/document/shared_ride_anthem.lrc")

        val vm = createLoadedViewModel()

        // --- PART A: MAIN PLAYER WITH THE SONG ---
        vm.importAudioFiles(listOf(audioUri))
        pumpUntil { vm.allTracks.value.any { it.uri == audioUri.toString() } }
        val mainTrack = vm.allTracks.value.first { it.uri == audioUri.toString() }

        vm.playTrack(mainTrack)
        pumpUntil { vm.uiState.value.currentTrack?.id == mainTrack.id }

        // Import .lrc into Main Player track
        vm.importLyricsFromUri(mainTrack.id, lrcUri)
        pumpUntil { vm.uiState.value.currentLyrics.size == 4 }

        assertTrue(LyricsParser.isSynced(vm.uiState.value.currentLyrics))
        assertEquals("Baris pertama lagu uji coba", vm.uiState.value.currentLyrics[0].text)
        assertEquals("Baris keempat tetap terbaca utuh tanpa terpotong sama sekali", vm.uiState.value.currentLyrics[3].text)
        assertEquals("Berhasil memuat lirik untuk lagu!", vm.uiState.value.importStatusMessage)
        vm.clearImportStatusMessage()

        vm.seekTo(9_000L)
        ShadowLooper.idleMainLooper()
        assertEquals(1, vm.uiState.value.activeLyricIndex)

        // --- PART B: HIDDEN MUSIC VAULT WITH THE EXACT SAME SONG & LRC ---
        vm.setupVaultPin("1357", "1357")
        pumpUntil { vm.uiState.value.isVaultUnlocked && vm.uiState.value.isVaultScreenOpen }

        // Add the exact same audio file into Vault via SAF picker
        vm.beginVaultDocumentPicker()
        vm.onAppBackgrounded()
        ShadowLooper.idleMainLooper()
        assertTrue("Vault stays unlocked while audio picker is active", vm.uiState.value.isVaultUnlocked)

        vm.onVaultDocumentPickerResult(listOf(audioUri))
        pumpUntil { vm.uiState.value.vaultTracks.any { it.uri == audioUri.toString() } }
        val vaultTrack = vm.uiState.value.vaultTracks.first { it.uri == audioUri.toString() }

        // Play inside Vault
        vm.playVaultTrack(vaultTrack)
        pumpUntil { vm.uiState.value.activeVaultTrack?.id == vaultTrack.id }

        // Launch .lrc picker while inside Vault (triggers ON_STOP too!)
        vm.beginVaultDocumentPicker()
        vm.onAppBackgrounded()
        ShadowLooper.idleMainLooper()
        assertTrue("Vault MUST NOT auto-lock while .lrc picker is open", vm.uiState.value.isVaultUnlocked)

        // Import exact same .lrc file into Vault song
        vm.importLyricsFromUri(vaultTrack.id, lrcUri)
        pumpUntil { vm.uiState.value.vaultLyrics.size == 4 }

        // Verify Vault lyrics loaded, status surfaced inside Vault, and synced seek works
        assertEquals(4, vm.uiState.value.vaultLyrics.size)
        assertEquals("Baris pertama lagu uji coba", vm.uiState.value.vaultLyrics[0].text)
        assertEquals("Melaju kencang di lintasan malam", vm.uiState.value.vaultLyrics[1].text)
        assertEquals("Berhasil memuat lirik untuk lagu di Vault!", vm.uiState.value.vaultStatusMessage)
        assertEquals(null, vm.uiState.value.importStatusMessage)

        vm.seekVaultTo(16_000L)
        ShadowLooper.idleMainLooper()
        assertEquals(2, vm.uiState.value.vaultActiveLyricIndex)

        // Also test updating/pasting lyrics directly inside Vault
        val updatedLyrics = "[00:01.00]Lirik tempelan baru di Vault\n[00:05.00]Baris kedua tetap sinkron"
        vm.updateTrackLyrics(vaultTrack.id, updatedLyrics)
        ShadowLooper.idleMainLooper()
        assertEquals(2, vm.uiState.value.vaultLyrics.size)
        assertEquals("Lirik tempelan baru di Vault", vm.uiState.value.vaultLyrics[0].text)

        // Locking Vault must clear sensitive Vault lyrics from memory
        vm.lockVault()
        ShadowLooper.idleMainLooper()
        assertFalse(vm.uiState.value.isVaultUnlocked)
        assertTrue(vm.uiState.value.vaultLyrics.isEmpty())
        assertEquals(-1, vm.uiState.value.vaultActiveLyricIndex)

        // Flush disk persistence & simulate full app restart -> re-unlock Vault -> lyrics persist!
        Thread.sleep(200L)
        ShadowLooper.idleMainLooper()
        val reopenedVm = createLoadedViewModel()
        reopenedVm.verifyVaultPin("1357")
        pumpUntil { reopenedVm.uiState.value.isVaultUnlocked }
        assertEquals(1, reopenedVm.uiState.value.vaultTracks.size)
        assertTrue(reopenedVm.uiState.value.vaultTracks.first().rawLyrics?.contains("Lirik tempelan baru di Vault") == true)

        val reopenedVaultTrack = reopenedVm.uiState.value.vaultTracks.first()
        reopenedVm.playVaultTrack(reopenedVaultTrack)
        pumpUntil { reopenedVm.uiState.value.vaultLyrics.size == 2 }
        assertEquals("Baris kedua tetap sinkron", reopenedVm.uiState.value.vaultLyrics[1].text)

        songFile.delete()
        lrcFile.delete()
    }

    @Test
    fun `02_plain text lyrics without timestamps do NOT fabricate fake sync timestamps`() {
        val parsed = LyricsParser.parse(plainTextLyrics)
        assertEquals(3, parsed.size)
        assertFalse("Plain text lyrics must NOT be marked synced", LyricsParser.isSynced(parsed))
        assertTrue(
            "Plain text lines must keep timestampMs = -1L instead of fake timestamps",
            parsed.all { !it.isSynced && it.timestampMs == -1L }
        )
        assertEquals(-1, LyricsParser.findActiveIndex(parsed, 0L))
        assertEquals(-1, LyricsParser.findActiveIndex(parsed, 15_000L))
        assertEquals(-1, LyricsParser.findActiveIndex(parsed, 60_000L))

        val synced = LyricsParser.parse(sameSongLrc)
        assertEquals(4, synced.size)
        assertTrue(LyricsParser.isSynced(synced))
        assertTrue(synced.all { it.isSynced && it.timestampMs >= 0L })
        assertEquals(0, LyricsParser.findActiveIndex(synced, 2_500L))
        assertEquals(3, LyricsParser.findActiveIndex(synced, 25_000L))
    }

    @Test
    fun `03_enlarged FullPlayerSheet lyrics panel displays multi-line non-clipped lyrics and static mode label`() {
        val track = Track(
            id = "vault_or_main_lyrics_test",
            title = "Night Sprint",
            artist = "Apex Riders",
            album = "Vault Session",
            durationMs = 190_000L,
            rawLyrics = plainTextLyrics
        )
        val staticLyrics = LyricsParser.parse(plainTextLyrics)

        composeTestRule.setContent {
            MyApplicationTheme {
                FullPlayerSheet(
                    track = track,
                    isPlaying = true,
                    currentPositionMs = 12_000L,
                    durationMs = 190_000L,
                    orderBadge = 1,
                    totalQueueCount = 3,
                    isShuffleActive = false,
                    repeatMode = PlaybackRepeatMode.OFF,
                    currentDecibels = -4.0f,
                    isSleepTimerActive = false,
                    sleepTimerRemainingSeconds = 0L,
                    audioProfileMode = AudioProfileMode.BALANCED,
                    currentLyrics = staticLyrics,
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
                    onClose = {}
                )
            }
        }

        val lyricsCard = composeTestRule.onNodeWithTag("mini_lyrics_window").performScrollTo()
        lyricsCard.assertIsDisplayed()
        composeTestRule.onNodeWithText("LIRIK LAGU (STATIS)", useUnmergedTree = true).assertIsDisplayed()
        val listNode = composeTestRule.onNodeWithTag("full_player_lyrics_list", useUnmergedTree = true)
        listNode.assertIsDisplayed()

        val listBounds = listNode.getBoundsInRoot()
        val heightDp = (listBounds.bottom - listBounds.top).value
        assertTrue("Enlarged lyrics list panel must be tall (>= 220dp), actual=$heightDp", heightDp >= 220f)

        composeTestRule.onNodeWithText("Baris satu tanpa penanda waktu", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Baris dua juga teks biasa", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp")
    fun `04_full screen SyncedLyricsView renders long synced lines without truncation on large tablet screen`() {
        val track = Track(
            id = "tablet_lyrics_test",
            title = "Turbo Horizon",
            artist = "Track Day",
            album = "Night Lap",
            durationMs = 240_000L,
            rawLyrics = sameSongLrc
        )
        val synced = LyricsParser.parse(sameSongLrc)

        composeTestRule.setContent {
            MyApplicationTheme {
                SyncedLyricsView(
                    track = track,
                    lyrics = synced,
                    activeLyricIndex = 3,
                    onSeekTo = {},
                    onClose = {},
                    onImportLyrics = {},
                    onPasteLyrics = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("synced_lyrics_screen").assertIsDisplayed()
        composeTestRule.onNodeWithText("LIRIK TERSINKRONISASI").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_lazy_list").assertIsDisplayed()
        composeTestRule.onNodeWithText("Baris keempat tetap terbaca utuh tanpa terpotong sama sekali").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_header_import_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_header_edit_btn").assertIsDisplayed()
    }

    @Test
    fun `05_PL Fusion redesigned drawables and full lockup branding load cleanly`() {
        val plFusionAssets = listOf(
            R.drawable.ic_playlish_symbol,
            R.drawable.ic_playlish_primary_logo,
            R.drawable.ic_playlish_app_icon_rounded,
            R.drawable.ic_playlish_monochrome,
            R.drawable.ic_playlish_notif_small,
            R.drawable.ic_launcher_foreground,
            R.drawable.ic_playlish_ride_logo
        )
        for (resId in plFusionAssets) {
            val drawable = ContextCompat.getDrawable(app, resId)
            assertNotNull("PL Fusion resource $resId must exist", drawable)
            assertTrue(drawable!!.intrinsicWidth > 0)
            assertTrue(drawable.intrinsicHeight > 0)
        }

        composeTestRule.setContent {
            MyApplicationTheme {
                PlayLishBrandLogo(variant = PlayLishLogoVariant.PRIMARY_LOCKUP)
            }
        }

        composeTestRule.onNodeWithText("PLAYLISH").assertIsDisplayed()
        composeTestRule.onNodeWithText("RIDE MODE").assertIsDisplayed()
    }

    private class MultiFileDocumentProvider(
        private val files: Map<String, Pair<File, String>>
    ) : ContentProvider() {
        override fun onCreate(): Boolean = true

        private fun resolve(uri: Uri): Pair<File, String> {
            val name = uri.lastPathSegment ?: ""
            return files[name] ?: throw java.io.FileNotFoundException("Unknown URI: $uri")
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
            val (file, _) = resolve(uri)
            val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            val cursor = MatrixCursor(cols)
            val row = arrayOfNulls<Any>(cols.size)
            for (i in cols.indices) {
                when (cols[i]) {
                    OpenableColumns.DISPLAY_NAME -> row[i] = file.name
                    OpenableColumns.SIZE -> row[i] = if (file.exists()) file.length() else 0L
                }
            }
            cursor.addRow(row)
            return cursor
        }

        override fun getType(uri: Uri): String = resolve(uri).second

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val (file, _) = resolve(uri)
            if (!file.exists()) throw java.io.FileNotFoundException(file.absolutePath)
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
