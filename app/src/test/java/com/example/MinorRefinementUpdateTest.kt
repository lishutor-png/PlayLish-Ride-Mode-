package com.example

import android.app.Application
import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioPlayerEngine
import com.example.data.model.AudioProfileMode
import com.example.data.model.Track
import com.example.data.storage.VaultStorage
import com.example.ui.components.MinimalistHeader
import com.example.ui.components.PlayLishBrandLogo
import com.example.ui.components.PlayLishLogoVariant
import com.example.ui.components.PlayLishSplashScreen
import com.example.ui.components.VaultAuthDialog
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.MusicPlayerViewModel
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
import org.robolectric.shadows.ShadowLooper
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class MinorRefinementUpdateTest {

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

    private fun makeVaultTrack(id: String, title: String, artist: String = "Secret Artist"): Track {
        return Track(
            id = id,
            title = title,
            artist = artist,
            album = "Hidden Vault",
            durationMs = 180_000L,
            isDeviceFile = false,
            category = "Vault",
            accentColor = 0xFFFF6D00
        )
    }

    // -----------------------------------------------------------------------
    // 1. Penggantian logo dan penyesuaian ukuran
    // -----------------------------------------------------------------------

    @Test
    fun `01_updated reference logo drawables load cleanly with valid dimensions`() {
        val resIds = listOf(
            R.drawable.ic_playlish_symbol_bitmap,
            R.drawable.ic_playlish_ride_logo,
            R.drawable.ic_playlish_primary_logo,
            R.drawable.ic_playlish_app_icon_rounded,
            R.drawable.ic_playlish_symbol,
            R.drawable.ic_playlish_monochrome,
            R.drawable.ic_playlish_notif_small,
            R.drawable.ic_launcher_foreground
        )
        for (id in resIds) {
            val drawable = ContextCompat.getDrawable(app, id)
            assertNotNull("Drawable $id must resolve without error", drawable)
            assertTrue("Drawable $id intrinsicWidth must be > 0", drawable!!.intrinsicWidth > 0)
            assertTrue("Drawable $id intrinsicHeight must be > 0", drawable.intrinsicHeight > 0)
        }
    }

    @Test
    fun `02_logo renders proportionally on splash screen across phone widths without oversizing or clipping`() {
        composeTestRule.setContent {
            MyApplicationTheme {
                Box(modifier = androidx.compose.ui.Modifier.width(340.dp)) {
                    PlayLishSplashScreen()
                }
            }
        }

        val bounds = composeTestRule.onNodeWithTag("splash_logo_image").getUnclippedBoundsInRoot()
        val widthDp = bounds.right.value - bounds.left.value
        val heightDp = bounds.bottom.value - bounds.top.value
        assertEquals(widthDp, heightDp, 1.5f)
        // Splash logo on narrow screen fits proportionally inside 64dp container (48dp image after 8dp padding)
        assertTrue("Splash logo image width ($widthDp) should be proportional and not oversized", widthDp in 40f..68f)
    }

    @Test
    fun `03_header auth dialog and vault brand logos preserve proportional sizing and triple tap`() {
        var tripleTapped = false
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

        val headerLogoBounds = composeTestRule.onNodeWithTag("app_logo_image").getUnclippedBoundsInRoot()
        val headerLogoWidth = headerLogoBounds.right.value - headerLogoBounds.left.value
        val headerLogoHeight = headerLogoBounds.bottom.value - headerLogoBounds.top.value
        assertEquals(headerLogoWidth, headerLogoHeight, 1.5f)
        assertTrue("Header logo width ($headerLogoWidth) should stay balanced (~30-34dp)", headerLogoWidth in 28f..36f)

        composeTestRule.onNodeWithTag("app_logo_image").performClick()
        composeTestRule.onNodeWithTag("app_logo_image").performClick()
        composeTestRule.onNodeWithTag("app_logo_image").performClick()
        composeTestRule.waitForIdle()
        assertTrue("Triple-tapping header logo must still trigger Hidden Music Vault auth", tripleTapped)
    }

    @Test
    fun `04_auth dialog logo renders proportionally without cropping`() {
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

        val authLogoBounds = composeTestRule.onNodeWithTag("vault_auth_brand_logo").getUnclippedBoundsInRoot()
        val w = authLogoBounds.right.value - authLogoBounds.left.value
        val h = authLogoBounds.bottom.value - authLogoBounds.top.value
        assertEquals(w, h, 1.5f)
        assertTrue("Auth logo width ($w) should be compact (~40-48dp)", w in 38f..50f)
    }

    // -----------------------------------------------------------------------
    // 2. Playlist favorit khusus Hidden Music Vault
    // -----------------------------------------------------------------------

    @Test
    fun `05_vault favorites are isolated persist encrypted across restart clean on vault removal and keep original track when unfavorited`() {
        val vm = createLoadedViewModel()
        vm.setupVaultPin("1357", "1357")
        pumpUntil { vm.uiState.value.isVaultUnlocked }

        val t1 = makeVaultTrack("v_track_1", "Midnight Ride")
        val t2 = makeVaultTrack("v_track_2", "Turbo Shadow")
        val t3 = makeVaultTrack("v_track_3", "Stealth Horizon")
        kotlinx.coroutines.runBlocking {
            vm.addDirectTrackToVaultForTesting(t1)
            vm.addDirectTrackToVaultForTesting(t2)
            vm.addDirectTrackToVaultForTesting(t3)
        }
        pumpUntil { vm.uiState.value.vaultTracks.size == 3 }

        // Add two songs to Vault Favorit
        vm.toggleVaultFavorite(t1.id)
        vm.toggleVaultFavorite(t3.id)
        assertEquals(setOf(t1.id, t3.id), vm.uiState.value.vaultFavoriteTrackIds)

        // Must remain completely isolated from main library playlists & favorites
        assertTrue(vm.uiState.value.playlists.none { pl -> pl.trackIds.any { it in setOf(t1.id, t2.id, t3.id) } })
        assertTrue(vm.allTracks.value.none { it.id in setOf(t1.id, t2.id, t3.id) })

        // Switching to Favorit filter restricts Vault queue strictly to Favorit tracks
        vm.setVaultFavoritesFilter(true)
        assertTrue(vm.uiState.value.isVaultFavoritesFilterActive)
        assertEquals(2, vm.uiState.value.vaultTotalQueueCount)

        // Play favorite song from Favorit queue and press Next -> cycles only between t1 and t3
        vm.playVaultTrack(t1)
        pumpUntil { vm.uiState.value.isVaultPlaying && vm.uiState.value.activeVaultTrack?.id == t1.id }
        vm.playVaultNext()
        pumpUntil { vm.uiState.value.activeVaultTrack?.id == t3.id }

        // Unfavorite t1 -> removes from Favorit list ONLY, keeps t1 inside Vault library
        vm.toggleVaultFavorite(t1.id)
        assertFalse(t1.id in vm.uiState.value.vaultFavoriteTrackIds)
        assertTrue(vm.uiState.value.vaultTracks.any { it.id == t1.id })
        assertEquals(1, vm.uiState.value.vaultTotalQueueCount)

        // Re-favorite t1 and test removing t3 completely from Vault -> cleans orphan favorite ID
        vm.toggleVaultFavorite(t1.id)
        assertEquals(setOf(t1.id, t3.id), vm.uiState.value.vaultFavoriteTrackIds)
        vm.removeTrackFromVault(t3.id)
        pumpUntil { vm.uiState.value.vaultTracks.size == 2 }
        assertFalse("Orphan favorite ID must be cleaned when track is deleted from Vault", t3.id in vm.uiState.value.vaultFavoriteTrackIds)
        assertEquals(setOf(t1.id), vm.uiState.value.vaultFavoriteTrackIds)

        // Lock clears sensitive favorite state & filter from UI state
        vm.lockVault()
        assertFalse(vm.uiState.value.isVaultUnlocked)
        assertTrue(vm.uiState.value.vaultFavoriteTrackIds.isEmpty())
        assertFalse(vm.uiState.value.isVaultFavoritesFilterActive)

        // Simulate app restart -> reload ViewModel & unlock Vault -> persistent encrypted favorites restored
        Thread.sleep(200L)
        ShadowLooper.idleMainLooper()
        val reopenedVm = createLoadedViewModel()
        reopenedVm.verifyVaultPin("1357")
        pumpUntil { reopenedVm.uiState.value.isVaultUnlocked }
        assertEquals(2, reopenedVm.uiState.value.vaultTracks.size)
        assertEquals(setOf(t1.id), reopenedVm.uiState.value.vaultFavoriteTrackIds)
    }

    @Test
    fun `06_vault screen renders Semua and Favorit tabs empty state and Love heart toggle reliably`() {
        val v1 = makeVaultTrack("ui_v1", "Secret Song Alpha")
        val v2 = makeVaultTrack("ui_v2", "Secret Song Beta")
        var filterFavorites = false
        var toggledFavId: String? = null
        var playedTrack: Track? = null
        val favIds = mutableSetOf(v1.id)

        composeTestRule.setContent {
            val stateFilter = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(filterFavorites) }
            val stateFavs = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(favIds.toSet()) }
            MyApplicationTheme {
                VaultScreen(
                    vaultTracks = listOf(v1, v2),
                    favoriteTrackIds = stateFavs.value,
                    isFavoritesFilterActive = stateFilter.value,
                    unavailableTrackIds = emptySet(),
                    activeTrack = v1,
                    isPlaying = false,
                    positionMs = 0L,
                    durationMs = 180_000L,
                    isShuffleEnabled = false,
                    shuffleOrderMap = emptyMap(),
                    queuePosition = 1,
                    totalQueueCount = 2,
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
                    onToggleFavorite = { id ->
                        toggledFavId = id
                        val next = stateFavs.value.toMutableSet()
                        if (!next.add(id)) next.remove(id)
                        stateFavs.value = next
                    },
                    onSelectFavoritesFilter = { favOnly ->
                        filterFavorites = favOnly
                        stateFilter.value = favOnly
                    },
                    onPlayTrack = { playedTrack = it },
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

        // Verify Vault logo is proportional
        val vLogoBounds = composeTestRule.onNodeWithTag("vault_brand_logo").getUnclippedBoundsInRoot()
        val vLogoW = vLogoBounds.right.value - vLogoBounds.left.value
        assertTrue("Vault header logo should be compact (~26-30dp)", vLogoW in 25f..32f)

        // Both tracks visible in Semua tab
        composeTestRule.onNodeWithTag("vault_tab_all").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vault_tab_favorites").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vault_track_row_${v1.id}").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vault_track_row_${v2.id}").assertIsDisplayed()

        // Switch to Favorit tab -> only v1 visible
        composeTestRule.onNodeWithTag("vault_tab_favorites").performClick()
        composeTestRule.onNodeWithTag("vault_track_row_${v1.id}").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("vault_track_row_${v2.id}").assertCountEquals(0)

        // Play directly from Favorit tab
        composeTestRule.onNodeWithTag("vault_track_row_${v1.id}").performClick()
        assertEquals(v1.id, playedTrack?.id)

        // Unfavorite last favorite item inside Favorit tab -> displays dedicated empty favorites state
        composeTestRule.onNodeWithTag("vault_fav_btn_${v1.id}").performClick()
        assertEquals(v1.id, toggledFavId)
        composeTestRule.onNodeWithTag("vault_favorites_empty_state").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vault_back_to_all_btn").performClick()

        // Back on Semua tab -> both tracks still exist safely in Vault
        composeTestRule.onNodeWithTag("vault_track_row_${v1.id}").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vault_track_row_${v2.id}").assertIsDisplayed()
    }

    // -----------------------------------------------------------------------
    // 3. Perbaikan fade-out otomatis menjelang akhir lagu (15s -> 20%)
    // -----------------------------------------------------------------------

    @Test
    fun `07_end of track fade starts at 15s smoothly interpolates sub-second down to 20 percent and adapts to short tracks`() {
        // Normal 3-minute song: full volume before 15s mark
        assertEquals(
            1.0f,
            AudioPlayerEngine.computeEndOfTrackFadeMultiplier(durationMs = 180_000L, positionMs = 120_000L),
            0.0001f
        )
        assertEquals(
            1.0f,
            AudioPlayerEngine.computeEndOfTrackFadeMultiplier(durationMs = 180_000L, positionMs = 165_000L),
            0.0001f
        )

        // Inside last 15s: sub-second monotonic decrease (smooth ramp, zero stair-stepping)
        val checkpointsMs = listOf(165_050L, 165_500L, 168_750L, 172_500L, 176_250L, 179_500L, 180_000L)
        val values = checkpointsMs.map { pos ->
            AudioPlayerEngine.computeEndOfTrackFadeMultiplier(durationMs = 180_000L, positionMs = pos)
        }
        for (i in 0 until values.lastIndex) {
            assertTrue(
                "Fade must decrease smoothly & strictly monotonically (${values[i]} -> ${values[i + 1]})",
                values[i] > values[i + 1]
            )
        }
        // Exact midpoint (7.5s left -> 50% between 1.00 and 0.20 = 0.60)
        assertEquals(0.60f, values[3], 0.001f)
        // End of track settles cleanly at 20% (0.20f)
        assertEquals(0.20f, values.last(), 0.0001f)

        // Short song (< 15 seconds, e.g., 10s duration) fades over its full 10s duration
        val shortStart = AudioPlayerEngine.computeEndOfTrackFadeMultiplier(
            durationMs = 10_000L,
            positionMs = 0L,
            activeFadeWindowMs = 10_000L
        )
        val shortMid = AudioPlayerEngine.computeEndOfTrackFadeMultiplier(
            durationMs = 10_000L,
            positionMs = 5_000L,
            activeFadeWindowMs = 10_000L
        )
        val shortEnd = AudioPlayerEngine.computeEndOfTrackFadeMultiplier(
            durationMs = 10_000L,
            positionMs = 10_000L,
            activeFadeWindowMs = 10_000L
        )
        assertEquals(1.0f, shortStart, 0.001f)
        assertEquals(0.60f, shortMid, 0.001f)
        assertEquals(0.20f, shortEnd, 0.001f)
    }

    @Test
    fun `08_engine seek pause resume next track reset sleep timer coexistence and system volume preservation`() {
        val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val initialSystemVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

        val engine = AudioPlayerEngine(
            context = app,
            onTrackCompleted = {}
        )
        val longTrack = Track(
            id = "fade_t1",
            title = "Fade Test 1",
            artist = "Tester",
            album = "Test",
            durationMs = 180_000L,
            isDeviceFile = false
        )
        val nextTrack = Track(
            id = "fade_t2",
            title = "Fade Test 2",
            artist = "Tester",
            album = "Test",
            durationMs = 180_000L,
            isDeviceFile = false
        )

        engine.setUserVolume(0.80f)
        engine.playTrack(longTrack)
        Thread.sleep(260L) // allow initial anti-pop fade-in (220ms) to reach 1.0f

        assertEquals(1.0f, engine.currentEndOfTrackFadeMultiplier, 0.001f)
        assertEquals(0.80f, engine.effectiveVolume, 0.01f)

        // Seek inside last 15s (to 170s = 10s left) and evaluate fade progression
        engine.seekTo(170_000L)
        val halfwayRemainingMul = engine.evaluateEndOfTrackFadeForTesting(positionMs = 175_000L, durationMs = 180_000L)
        assertEquals(0.60f, halfwayRemainingMul, 0.01f)
        // Expected effective volume = 0.80 * 0.60 = 0.48
        assertEquals(0.48f, engine.effectiveVolume, 0.02f)

        // Coexist with Sleep Timer fade-out via minOf (no double attenuation!)
        engine.setFadeMultiplier(0.30f) // Sleep timer lower than end-of-track fade (0.60f)
        assertEquals(0.24f, engine.effectiveVolume, 0.02f) // 0.80 * min(0.30, 0.60) = 0.24 (NOT 0.80*0.30*0.60=0.144)
        engine.setFadeMultiplier(1.0f) // Cancel sleep timer restores 0.80 * 0.60 = 0.48
        assertEquals(0.48f, engine.effectiveVolume, 0.02f)

        // Pause must freeze fade state cleanly
        engine.pause()
        val pausedFade = engine.currentEndOfTrackFadeMultiplier
        Thread.sleep(150L)
        assertEquals(pausedFade, engine.currentEndOfTrackFadeMultiplier, 0.001f)

        // Seek backward before the 15s window restores 100% normal volume immediately
        engine.seekTo(90_000L)
        assertEquals(1.0f, engine.currentEndOfTrackFadeMultiplier, 0.001f)
        assertEquals(0.80f, engine.effectiveVolume, 0.01f)

        // Fade down near end, then switch track -> next track immediately resets multiplier to 1.0f
        engine.seekTo(175_000L)
        engine.evaluateEndOfTrackFadeForTesting(positionMs = 179_000L, durationMs = 180_000L)
        assertTrue(engine.currentEndOfTrackFadeMultiplier < 0.50f)

        engine.playTrack(nextTrack)
        Thread.sleep(260L)
        assertEquals(1.0f, engine.currentEndOfTrackFadeMultiplier, 0.001f)
        assertEquals(0.80f, engine.effectiveVolume, 0.01f)

        engine.stop()

        // Android system volume & userVolume setting remain completely untouched
        assertEquals(80, engine.currentUserVolumePercent)
        assertEquals(initialSystemVol, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))
    }
}
