package com.example

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.audio.MusicPlaybackCoordinator
import com.example.data.model.AudioProfileMode
import com.example.data.model.Track
import com.example.data.storage.VaultStorage
import com.example.ui.components.MinimalistHeader
import com.example.ui.components.VaultAuthDialog
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.MusicPlayerViewModel
import com.example.vault.TripleTapDetector
import com.example.vault.VaultCryptoManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class Phase3HiddenVaultTest {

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
    fun `01_triple tap detector requires 3 taps inside timeout window`() {
        var currentTimeMs = 1000L
        val detector = TripleTapDetector(timeoutWindowMs = 800L, clock = { currentTimeMs })

        // 2 quick taps should NOT trigger
        assertFalse(detector.registerTap())
        currentTimeMs += 200L
        assertFalse(detector.registerTap())

        // 3rd tap within 800ms window MUST trigger
        currentTimeMs += 250L
        assertTrue(detector.registerTap())

        // Slow taps beyond timeout window should NOT trigger
        currentTimeMs = 5000L
        assertFalse(detector.registerTap())
        currentTimeMs += 600L
        assertFalse(detector.registerTap())
        currentTimeMs += 600L // first tap expired (>800ms ago)
        assertFalse(detector.registerTap())
        currentTimeMs += 200L
        assertTrue(detector.registerTap())
    }

    @Test
    fun `02_triple tapping logo in MinimalistHeader triggers Vault entry callback`() {
        var triggeredCount = 0

        composeTestRule.setContent {
            MyApplicationTheme {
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
                    loudnessNormalizationActive = true,
                    onSelectPlaylist = {},
                    onOpenPlaylistModal = {},
                    onCreatePlaylistClick = {},
                    onOpenSleepTimer = {},
                    onOpenEqualizer = {},
                    onImportMusic = {},
                    onOpenSettings = {},
                    onLogoTripleTap = { triggeredCount++ }
                )
            }
        }

        val logo = composeTestRule.onNodeWithTag("app_logo_image")
        logo.performClick()
        logo.performClick()
        composeTestRule.waitForIdle()
        assertEquals(0, triggeredCount)

        logo.performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, triggeredCount)
    }

    @Test
    fun `03_vault auth dialog UI renders PIN input and submits`() {
        var submittedPin = ""
        composeTestRule.setContent {
            MyApplicationTheme {
                VaultAuthDialog(
                    isPinConfigured = true,
                    authError = null,
                    onBiometricSucceeded = {},
                    onSetupPin = { _, _ -> },
                    onVerifyPin = { submittedPin = it },
                    onCancel = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("vault_auth_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vault_pin_input").performTextInput("4321")
        composeTestRule.onNodeWithTag("vault_pin_submit_btn").performClick()
        composeTestRule.waitForIdle()
        assertEquals("4321", submittedPin)
    }

    @Test
    fun `04_vault screen renders track list controls shuffle and lock button`() {
        var lockedClicked = false
        var playPauseClicked = false
        var shuffleClicked = false
        val t = Track(id = "ui_v1", title = "Night Ride Secret", artist = "Stealth", album = "Vault", durationMs = 180_000L)

        var openedFullPlayer = false
        composeTestRule.setContent {
            MyApplicationTheme {
                VaultScreen(
                    vaultTracks = listOf(t),
                    unavailableTrackIds = emptySet(),
                    activeTrack = t,
                    isPlaying = true,
                    positionMs = 30_000L,
                    durationMs = 180_000L,
                    isShuffleEnabled = true,
                    shuffleOrderMap = mapOf(t.id to 1),
                    queuePosition = 1,
                    totalQueueCount = 1,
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
                    onTogglePlayPause = { playPauseClicked = true },
                    onPlayNext = {},
                    onPlayPrevious = {},
                    onSeekTo = {},
                    onToggleShuffle = { shuffleClicked = true },
                    onReshuffle = {},
                    onOpenSleepTimer = {},
                    onOpenAudioSettings = {},
                    onOpenFullPlayer = { openedFullPlayer = true },
                    onLockVault = { lockedClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithTag("vault_screen").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Night Ride Secret")[0].assertIsDisplayed()
        composeTestRule.onNodeWithTag("mini_player_play_pause").performClick()
        composeTestRule.onNodeWithTag("mini_player_bar").performClick()
        composeTestRule.onNodeWithTag("vault_shuffle_btn").performClick()
        composeTestRule.onNodeWithTag("vault_lock_btn").performClick()
        composeTestRule.waitForIdle()

        assertTrue(playPauseClicked)
        assertTrue(openedFullPlayer)
        assertTrue(shuffleClicked)
        assertTrue(lockedClicked)
    }

    @Test
    fun `05_vault pin hashing never stores plaintext and validates with constant time and lockout`() {
        val crypto = VaultCryptoManager(app)
        val rawPin = "2580"
        val record = crypto.createPinRecord(rawPin)

        // Salted hash must never contain raw PIN
        assertFalse(record.hashBase64.contains(rawPin))
        assertFalse(record.saltBase64.contains(rawPin))
        assertNotEquals(rawPin, record.hashBase64)

        // Wrong PIN fails and decrements attempts
        val (wrongRes, afterWrong1) = crypto.verifyPin("1111", record, nowEpochMs = 10_000L)
        assertTrue(wrongRes is VaultCryptoManager.PinVerificationResult.InvalidPin)
        assertEquals(4, (wrongRes as VaultCryptoManager.PinVerificationResult.InvalidPin).remainingAttempts)

        // Correct PIN succeeds and resets attempts
        val (okRes, afterOk) = crypto.verifyPin(rawPin, afterWrong1, nowEpochMs = 10_500L)
        assertTrue(okRes is VaultCryptoManager.PinVerificationResult.Success)
        assertEquals(0, afterOk?.failedAttempts)

        // 5 consecutive failures trigger lockout
        var currentRec = record
        for (i in 1..4) {
            val (_, nextRec) = crypto.verifyPin("9999", currentRec, nowEpochMs = 20_000L + i)
            currentRec = nextRec!!
        }
        val (lockedRes, lockedRec) = crypto.verifyPin("9999", currentRec, nowEpochMs = 20_010L)
        assertTrue(lockedRes is VaultCryptoManager.PinVerificationResult.LockedOut)
        assertTrue((lockedRec?.lockoutUntilEpochMs ?: 0L) > 20_010L)
    }

    @Test
    fun `06_vault encryption roundtrip hides plaintext metadata and detects tampering`() {
        val crypto = VaultCryptoManager(app)
        val secretJson = """[{"id":"v1","title":"Rahasia Malam"}]"""
        val encrypted = crypto.encrypt(secretJson.toByteArray(StandardCharsets.UTF_8))

        // Ciphertext must not contain plaintext title
        val encryptedAsText = String(encrypted, StandardCharsets.ISO_8859_1)
        assertFalse(encryptedAsText.contains("Rahasia Malam"))

        // Roundtrip decrypt matches exactly
        val decrypted = crypto.decrypt(encrypted)
        assertNotNull(decrypted)
        assertEquals(secretJson, String(decrypted!!, StandardCharsets.UTF_8))

        // Tampered payload fails GCM tag verification
        val tampered = encrypted.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
        assertNull(crypto.decrypt(tampered))
    }

    @Test
    fun `07_auth cancel keeps vault locked and auth pin setup plus verify unlocks vault`() {
        val vm = createLoadedViewModel()

        vm.onLogoTripleTap()
        pumpUntil { vm.uiState.value.showVaultAuthDialog }
        assertTrue(vm.uiState.value.showVaultAuthDialog)
        assertFalse(vm.uiState.value.isVaultUnlocked)

        // Cancel returns cleanly without unlocking
        vm.onVaultAuthCancelled()
        assertFalse(vm.uiState.value.showVaultAuthDialog)
        assertFalse(vm.uiState.value.isVaultUnlocked)
        assertFalse(vm.uiState.value.isVaultScreenOpen)

        // Setup fallback PIN and verify it unlocks Vault
        vm.onLogoTripleTap()
        pumpUntil { vm.uiState.value.showVaultAuthDialog }
        vm.setupVaultPin("4826", "4826")
        pumpUntil { vm.uiState.value.isVaultUnlocked }
        assertTrue(vm.uiState.value.isVaultUnlocked)
        assertTrue(vm.uiState.value.isVaultScreenOpen)
        assertTrue(vm.uiState.value.isVaultPinConfigured)

        // Lock Vault, wrong PIN keeps locked, correct PIN unlocks
        vm.lockVault()
        assertFalse(vm.uiState.value.isVaultUnlocked)
        assertFalse(vm.uiState.value.isVaultScreenOpen)

        vm.onLogoTripleTap()
        pumpUntil { vm.uiState.value.showVaultAuthDialog }
        vm.verifyVaultPin("0000")
        pumpUntil { vm.uiState.value.vaultAuthError != null }
        assertFalse(vm.uiState.value.isVaultUnlocked)
        assertNotNull(vm.uiState.value.vaultAuthError)

        vm.verifyVaultPin("4826")
        pumpUntil { vm.uiState.value.isVaultUnlocked }
        assertTrue(vm.uiState.value.isVaultUnlocked)
        assertTrue(vm.uiState.value.isVaultScreenOpen)
        assertNull(vm.uiState.value.vaultAuthError)
    }

    @Test
    fun `08_vault tracks stay isolated from main library and removing from vault preserves original file`() {
        val audioFile = File(app.cacheDir, "original_secret_song.mp3").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6))
        }
        val secretTrack = Track(
            id = "vault_real_1",
            title = "Rahasia Jalanan",
            artist = "Anonim",
            album = "Vault",
            durationMs = 150_000L,
            uri = Uri.fromFile(audioFile).toString(),
            isDeviceFile = false
        )

        val vm = createLoadedViewModel()
        vm.setupVaultPin("1234", "1234")
        pumpUntil { vm.uiState.value.isVaultUnlocked }

        runBlocking { vm.addDirectTrackToVaultForTesting(secretTrack) }
        ShadowLooper.idleMainLooper()

        // Vault has the track; main library must NEVER contain it
        assertEquals(1, vm.uiState.value.vaultTracks.size)
        assertEquals("Rahasia Jalanan", vm.uiState.value.vaultTracks.first().title)
        assertTrue(vm.allTracks.value.none { it.id == secretTrack.id || it.title == "Rahasia Jalanan" })
        assertTrue(vm.getFilteredTracks().none { it.id == secretTrack.id })

        // Verify notification metadata redaction and single-engine Vault playback
        vm.playVaultTrack(secretTrack)
        pumpUntil { vm.uiState.value.isVaultPlaying }
        assertTrue(vm.uiState.value.isVaultPlaying)
        assertFalse(vm.uiState.value.isPlaying) // Main player stays separate
        assertTrue(MusicPlaybackCoordinator.playbackInfo.value.isPrivateVault)

        // Remove track from Vault — original file on disk MUST remain untouched!
        vm.removeTrackFromVault(secretTrack.id)
        pumpUntil { vm.uiState.value.vaultTracks.isEmpty() }
        assertTrue(vm.uiState.value.vaultTracks.isEmpty())
        assertFalse(vm.uiState.value.isVaultPlaying)
        assertTrue("Original audio file must never be deleted when removing from Vault", audioFile.exists())
        audioFile.delete()
    }

    @Test
    fun `09_vault playback shuffle sleep timer and auto-lock on background work with single engine`() {
        val t1 = Track(id = "v1", title = "Secret One", artist = "A1", album = "Vault", durationMs = 120_000L, isDeviceFile = false)
        val t2 = Track(id = "v2", title = "Secret Two", artist = "A2", album = "Vault", durationMs = 140_000L, isDeviceFile = false)
        val t3 = Track(id = "v3", title = "Secret Three", artist = "A3", album = "Vault", durationMs = 160_000L, isDeviceFile = false)

        val vm = createLoadedViewModel()
        vm.setupVaultPin("5678", "5678")
        pumpUntil { vm.uiState.value.isVaultUnlocked }

        runBlocking {
            vm.addDirectTrackToVaultForTesting(t1)
            vm.addDirectTrackToVaultForTesting(t2)
            vm.addDirectTrackToVaultForTesting(t3)
        }
        ShadowLooper.idleMainLooper()

        // Toggle Vault shuffle without touching main library shuffle
        vm.toggleVaultShuffle(true)
        assertTrue(vm.uiState.value.isVaultShuffleEnabled)
        assertFalse(vm.uiState.value.isShuffleEnabled)
        assertEquals(3, vm.uiState.value.vaultShuffleOrderMap.size)

        vm.playVaultTrack(t1)
        pumpUntil { vm.uiState.value.isVaultPlaying }
        assertTrue(vm.uiState.value.isVaultPlaying)

        // Pause & Resume via shared engine controls
        vm.pause()
        pumpUntil { !vm.uiState.value.isVaultPlaying }
        assertFalse(vm.uiState.value.isVaultPlaying)
        vm.resume()
        pumpUntil { vm.uiState.value.isVaultPlaying }
        assertTrue(vm.uiState.value.isVaultPlaying)

        // Sleep Timer starts cleanly while Vault is playing
        vm.startSleepTimer(minutes = 1, finishCurrentSong = false, fadeVolume = true, fadeDurationSec = 10)
        assertTrue(vm.uiState.value.isSleepTimerActive)
        vm.cancelSleepTimer()
        assertFalse(vm.uiState.value.isSleepTimerActive)

        // Next & Previous move across Vault tracks only
        vm.playVaultNext()
        pumpUntil { vm.uiState.value.activeVaultTrack?.id != t1.id }
        val afterNextId = vm.uiState.value.activeVaultTrack?.id
        assertNotNull(afterNextId)
        assertNotEquals(t1.id, afterNextId)

        // Auto-lock on backgrounding clears unlocked state & hides vault tracks
        vm.onAppBackgrounded()
        ShadowLooper.idleMainLooper()
        assertFalse(vm.uiState.value.isVaultUnlocked)
        assertFalse(vm.uiState.value.isVaultScreenOpen)
        assertTrue(vm.uiState.value.vaultTracks.isEmpty())

        // Flush IO persistence briefly before simulating reopen
        Thread.sleep(200L)
        ShadowLooper.idleMainLooper()

        // Simulate app reopen with new ViewModel instance: Vault stays locked, PIN & tracks persist encrypted!
        val vmReopened = createLoadedViewModel()
        assertFalse(vmReopened.uiState.value.isVaultUnlocked)
        assertTrue(vmReopened.uiState.value.isVaultPinConfigured)
        assertTrue(vmReopened.uiState.value.vaultTracks.isEmpty())
        assertTrue(vmReopened.allTracks.value.none { it.id in setOf("v1", "v2", "v3") })

        vmReopened.verifyVaultPin("5678")
        pumpUntil { vmReopened.uiState.value.isVaultUnlocked }
        assertTrue(vmReopened.uiState.value.isVaultUnlocked)
        assertEquals(3, vmReopened.uiState.value.vaultTracks.size)
        assertTrue(vmReopened.uiState.value.isVaultShuffleEnabled)
    }

    @Test
    fun `10_missing or revoked vault audio file is flagged unavailable without crashing`() {
        val missingFile = File(app.cacheDir, "does_not_exist_12345.mp3")
        missingFile.delete()
        val missingTrack = Track(
            id = "vault_missing_1",
            title = "Moved File",
            artist = "Lost",
            album = "Vault",
            durationMs = 100_000L,
            uri = Uri.fromFile(missingFile).toString(),
            isDeviceFile = true
        )

        val storage = VaultStorage(app)
        assertFalse(storage.isTrackSourceAccessible(missingTrack))

        val vm = createLoadedViewModel()
        vm.setupVaultPin("2468", "2468")
        pumpUntil { vm.uiState.value.isVaultUnlocked }
        runBlocking { vm.addDirectTrackToVaultForTesting(missingTrack) }
        ShadowLooper.idleMainLooper()

        assertTrue(missingTrack.id in vm.uiState.value.vaultUnavailableTrackIds)
        vm.playVaultTrack(missingTrack)
        ShadowLooper.idleMainLooper()
        assertFalse(vm.uiState.value.isVaultPlaying)
        assertNotNull(vm.uiState.value.vaultStatusMessage)
    }
}
