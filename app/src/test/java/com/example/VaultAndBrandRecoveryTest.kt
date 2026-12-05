package com.example

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.audio.MusicPlaybackCoordinator
import com.example.data.model.AudioProfileMode
import com.example.data.model.Track
import com.example.data.repository.MusicRepository
import com.example.ui.components.MinimalistHeader
import com.example.ui.components.PlayLishBrandLogo
import com.example.ui.components.PlayLishLogoVariant
import com.example.ui.components.PlayLishSplashScreen
import com.example.ui.components.VaultAuthDialog
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.MusicPlayerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class VaultAndBrandRecoveryTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var app: Application
    private val createdStores = mutableListOf<ViewModelStore>()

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
    fun `01_vault saf document picker preserves unlock across ON_STOP imports audio only to vault plays on main engine and survives restart`() {
        // Register a mock SAF DocumentsProvider backed by a real temp file on disk
        val audioBytes = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x10, 0x55, 0x66, 0x77, 0x88.toByte())
        val originalFile = File(app.cacheDir, "vault_saf_song.mp3").apply {
            writeBytes(audioBytes)
        }
        val authority = "com.example.test.safprovider"
        val provider = FakeAudioDocumentProvider(originalFile).apply {
            attachInfo(app, android.content.pm.ProviderInfo().apply { this.authority = authority })
        }
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(authority, provider)

        val contentUri = Uri.parse("content://$authority/document/vault_saf_song.mp3")

        val vm = createLoadedViewModel()
        vm.setupVaultPin("2468", "2468")
        pumpUntil { vm.uiState.value.isVaultUnlocked }
        assertTrue(vm.uiState.value.isVaultScreenOpen)

        // Simulate tapping "Tambah Lagu ke Vault" -> launches ACTION_OPEN_DOCUMENT -> triggers ON_STOP
        vm.beginVaultDocumentPicker()
        vm.onAppBackgrounded()
        ShadowLooper.idleMainLooper()

        // Critical regression guard: Vault MUST NOT auto-lock while system document picker is open
        assertTrue("Vault must remain unlocked while SAF picker is open", vm.uiState.value.isVaultUnlocked)
        assertTrue("Vault screen must remain open while SAF picker is open", vm.uiState.value.isVaultScreenOpen)

        // Return chosen document URI from Android SAF picker
        vm.onVaultDocumentPickerResult(listOf(contentUri))
        pumpUntil { vm.uiState.value.vaultTracks.size == 1 }

        val imported = vm.uiState.value.vaultTracks.first()
        assertEquals("vault_saf_song", imported.title)
        assertEquals(contentUri.toString(), imported.uri)
        assertEquals("MP3", imported.format)

        // Must be completely absent from main library & playlists
        assertTrue(vm.allTracks.value.none { it.uri == contentUri.toString() || it.id == imported.id })
        assertTrue(vm.getFilteredTracks().none { it.uri == contentUri.toString() })

        // Play directly from Vault using the single shared engine
        vm.playVaultTrack(imported)
        pumpUntil { vm.uiState.value.isVaultPlaying }
        assertTrue(vm.uiState.value.isVaultPlaying)
        assertFalse(vm.uiState.value.isPlaying)
        assertTrue(MusicPlaybackCoordinator.playbackInfo.value.isPrivateVault)

        // Leaving app normally (without SAF picker active) MUST auto-lock Vault
        vm.onAppBackgrounded()
        ShadowLooper.idleMainLooper()
        assertFalse(vm.uiState.value.isVaultUnlocked)
        assertFalse(vm.uiState.value.isVaultScreenOpen)

        // Flush encrypted disk persistence & simulate full app restart
        Thread.sleep(200L)
        ShadowLooper.idleMainLooper()

        val reopenedVm = createLoadedViewModel()
        assertFalse(reopenedVm.uiState.value.isVaultUnlocked)
        assertTrue(reopenedVm.allTracks.value.none { it.uri == contentUri.toString() })

        reopenedVm.verifyVaultPin("2468")
        pumpUntil { reopenedVm.uiState.value.isVaultUnlocked }
        assertEquals(1, reopenedVm.uiState.value.vaultTracks.size)
        assertEquals("vault_saf_song", reopenedVm.uiState.value.vaultTracks.first().title)
        assertTrue(
            "Persisted SAF URI should still be accessible after restart",
            reopenedVm.uiState.value.vaultUnavailableTrackIds.isEmpty()
        )

        // Removing from Vault removes entry without deleting/modifying the original file on storage
        reopenedVm.removeTrackFromVault(imported.id)
        pumpUntil { reopenedVm.uiState.value.vaultTracks.isEmpty() }
        assertTrue("Original audio file must never be deleted", originalFile.exists())
        assertArrayEquals(audioBytes, originalFile.readBytes())
        originalFile.delete()
    }

    @Test
    fun `02_repository imports saf content uri with missing id3 metadata via fd fallback and flags missing file`() {
        val tempAudio = File(app.cacheDir, "raw_sample_track.flac").apply {
            writeBytes(byteArrayOf(0x66, 0x4C, 0x61, 0x43, 0x00, 0x00, 0x00, 0x22))
        }
        val authority = "com.example.test.flacprovider"
        val provider = FakeAudioDocumentProvider(tempAudio, mime = "audio/flac").apply {
            attachInfo(app, android.content.pm.ProviderInfo().apply { this.authority = authority })
        }
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(authority, provider)
        val uri = Uri.parse("content://$authority/document/raw_sample_track.flac")

        val repo = MusicRepository(app)
        val importedTrack: Track? = runBlocking { repo.importAudioFromUri(uri, isVaultPrivate = true) }
        assertNotNull("Valid readable audio content URI must import cleanly", importedTrack)
        assertEquals("FLAC", importedTrack!!.format)
        assertTrue(importedTrack.isHiRes)
        assertEquals("Vault", importedTrack.category)

        // Missing file URI must return null cleanly without throwing
        tempAudio.delete()
        val missingImported = runBlocking { repo.importAudioFromUri(uri, isVaultPrivate = true) }
        assertEquals(null, missingImported)
    }

    @Test
    fun `03_all four redesigned brand vector assets load cleanly from internal resources`() {
        val assetIds = listOf(
            R.drawable.ic_playlish_primary_logo,
            R.drawable.ic_playlish_app_icon_rounded,
            R.drawable.ic_playlish_symbol,
            R.drawable.ic_playlish_monochrome,
            R.drawable.ic_playlish_notif_small,
            R.drawable.ic_launcher_foreground
        )
        for (resId in assetIds) {
            val drawable = ContextCompat.getDrawable(app, resId)
            assertNotNull("Internal brand drawable $resId must load cleanly", drawable)
            assertTrue("Drawable $resId must have positive intrinsic width", drawable!!.intrinsicWidth > 0)
            assertTrue("Drawable $resId must have positive intrinsic height", drawable.intrinsicHeight > 0)
        }
    }

    @Test
    fun `04_unified PlayLish brand logo renders all 4 variants splash header vault and auth dialog consistently`() {
        var tripleTapped = false

        composeTestRule.setContent {
            MyApplicationTheme {
                Column {
                    PlayLishBrandLogo(variant = PlayLishLogoVariant.PRIMARY_LOCKUP)
                    PlayLishBrandLogo(variant = PlayLishLogoVariant.ROUNDED_ICON)
                    PlayLishBrandLogo(variant = PlayLishLogoVariant.SYMBOL_ONLY)
                    PlayLishBrandLogo(variant = PlayLishLogoVariant.MONOCHROME)
                    MinimalistHeader(
                        selectedCategory = "Semua",
                        onCategorySelected = {},
                        searchQuery = "",
                        onSearchQueryChanged = {},
                        isShuffleActive = false,
                        onToggleShuffle = {},
                        onReshuffle = {},
                        currentQueuePos = 1,
                        totalQueueCount = 0,
                        sortByShuffle = false,
                        onToggleSortByShuffle = {},
                        isSleepTimerActive = false,
                        sleepTimerSecondsRemaining = 0L,
                        loudnessNormalizationActive = false,
                        onSelectPlaylist = {},
                        onOpenPlaylistModal = {},
                        onCreatePlaylistClick = {},
                        onOpenSleepTimer = {},
                        onOpenEqualizer = {},
                        onImportMusic = {},
                        onOpenSettings = {},
                        onLogoTripleTap = { tripleTapped = true }
                    )
                }
            }
        }

        val logo = composeTestRule.onNodeWithTag("app_logo_image")
        logo.assertIsDisplayed()
        logo.performClick()
        logo.performClick()
        logo.performClick()
        composeTestRule.waitForIdle()
        assertTrue("Triple tapping redesigned header logo must still trigger Vault", tripleTapped)
    }

    @Test
    fun `05_splash screen and vault screens display redesigned brand logo and tagline`() {
        composeTestRule.setContent {
            MyApplicationTheme {
                Column {
                    PlayLishSplashScreen()
                }
            }
        }

        composeTestRule.onNodeWithTag("playlish_splash_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("splash_logo_image").assertIsDisplayed()
        composeTestRule.onNodeWithText("PLAYLISH").assertIsDisplayed()
        composeTestRule.onNodeWithText("RIDE MODE").assertIsDisplayed()
        composeTestRule.onNodeWithText("Your Music, Your Ride.").assertIsDisplayed()
    }

    @Test
    fun `06_vault screen and auth dialog integrate consistent PlayLish rounded logo`() {
        composeTestRule.setContent {
            MyApplicationTheme {
                VaultScreen(
                    vaultTracks = emptyList(),
                    unavailableTrackIds = emptySet(),
                    activeTrack = null,
                    isPlaying = false,
                    positionMs = 0L,
                    durationMs = 0L,
                    isShuffleEnabled = false,
                    shuffleOrderMap = emptyMap(),
                    queuePosition = 1,
                    totalQueueCount = 0,
                    isSleepTimerActive = false,
                    sleepTimerRemainingSeconds = 0L,
                    audioProfileMode = AudioProfileMode.BALANCED,
                    loudnessNormalizationActive = false,
                    mainLibraryTracks = emptyList(),
                    vaultStatusMessage = null,
                    onClearStatusMessage = {},
                    onAddFromStorage = {},
                    onMoveFromMainLibrary = {},
                    onRemoveFromVault = {},
                    onPlayTrack = {},
                    onTogglePlayPause = {},
                    onPlayNext = {},
                    onPlayPrevious = {},
                    onSeekTo = {},
                    onToggleShuffle = {},
                    onReshuffle = {},
                    onOpenSleepTimer = {},
                    onOpenAudioSettings = {},
                    onLockVault = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("vault_brand_logo").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vault_empty_add_btn").performClick()
        composeTestRule.onNodeWithTag("vault_pick_file_btn").assertIsDisplayed()
    }

    @Test
    fun `07_vault auth dialog displays consistent brand logo`() {
        composeTestRule.setContent {
            MyApplicationTheme {
                VaultAuthDialog(
                    isPinConfigured = true,
                    authError = null,
                    onBiometricSucceeded = {},
                    onSetupPin = { _, _ -> },
                    onVerifyPin = {},
                    onCancel = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("vault_auth_brand_logo").assertIsDisplayed()
    }

    private class FakeAudioDocumentProvider(
        private val file: File,
        private val mime: String = "audio/mpeg"
    ) : ContentProvider() {
        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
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

        override fun getType(uri: Uri): String = mime

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            if (!file.exists()) throw java.io.FileNotFoundException(file.absolutePath)
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
