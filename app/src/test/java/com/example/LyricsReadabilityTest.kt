package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.model.AudioProfileMode
import com.example.data.model.LyricLine
import com.example.data.model.Track
import com.example.ui.components.FullPlayerSheet
import com.example.ui.components.LyricsContrastPalette
import com.example.ui.components.SyncedLyricsView
import com.example.ui.components.computeLyricsVisibleRange
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.PlaybackRepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class LyricsReadabilityTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val tenSyncedLines = (1..10).map { i ->
        LyricLine(timestampMs = i * 5000L, text = "Baris lirik ke-$i yang sangat jelas")
    }

    private val sampleTrack = Track(
        id = "readability_track",
        title = "Cahaya Malam",
        artist = "PlayLish",
        album = "Ride",
        durationMs = 180_000L
    )

    @Test
    fun `computeLyricsVisibleRange always returns focused 4-5 line window`() {
        assertEquals(IntRange.EMPTY, computeLyricsVisibleRange(0, -1, true, maxLines = 5))
        assertEquals(0 until 3, computeLyricsVisibleRange(3, 1, true, maxLines = 5))
        assertEquals(0 until 5, computeLyricsVisibleRange(10, 0, true, maxLines = 5))
        assertEquals(0 until 5, computeLyricsVisibleRange(10, 1, true, maxLines = 5))
        assertEquals(2 until 7, computeLyricsVisibleRange(10, 4, true, maxLines = 5))
        assertEquals(5 until 10, computeLyricsVisibleRange(10, 9, true, maxLines = 5))
        assertEquals(0 until 5, computeLyricsVisibleRange(10, -1, false, maxLines = 5))
    }

    @Test
    fun `LyricsContrastPalette switches text polarity automatically for dark and light backgrounds`() {
        val darkPalette = LyricsContrastPalette.forBackground(Color(0xFF0A0C10))
        assertTrue(darkPalette.isDarkBackground)
        assertTrue("Active text on dark bg must be bright", darkPalette.activeText.luminance() > 0.85f)
        assertTrue("Upcoming text on dark bg must be bright", darkPalette.upcomingText.luminance() > 0.75f)
        assertTrue("Past text on dark bg must remain readable", darkPalette.pastText.luminance() > 0.55f)
        assertTrue("Static text on dark bg must be bright", darkPalette.staticText.luminance() > 0.85f)

        val lightPalette = LyricsContrastPalette.forBackground(Color(0xFFF7F8FA))
        assertFalse(lightPalette.isDarkBackground)
        assertTrue("Active text on light bg must be dark", lightPalette.activeText.luminance() < 0.08f)
        assertTrue("Upcoming text on light bg must be dark", lightPalette.upcomingText.luminance() < 0.12f)
        assertTrue("Past text on light bg must remain readable dark", lightPalette.pastText.luminance() < 0.20f)
        assertTrue("Static text on light bg must be dark", lightPalette.staticText.luminance() < 0.08f)
    }

    @Test
    fun `FullPlayerSheet displays focused 5-line window and counter`() {
        composeTestRule.setContent {
            MyApplicationTheme {
                FullPlayerSheet(
                    track = sampleTrack,
                    isPlaying = true,
                    currentPositionMs = 25_000L,
                    durationMs = 180_000L,
                    orderBadge = 1,
                    totalQueueCount = 1,
                    isShuffleActive = false,
                    repeatMode = PlaybackRepeatMode.OFF,
                    currentDecibels = -5f,
                    isSleepTimerActive = false,
                    sleepTimerRemainingSeconds = 0L,
                    audioProfileMode = AudioProfileMode.BALANCED,
                    currentLyrics = tenSyncedLines,
                    activeLyricIndex = 4, // 0-based -> line 5; window 2..6 (lines 3..7)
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

        composeTestRule.onNodeWithTag("mini_lyrics_window").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("3–7/10", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Baris lirik ke-5 yang sangat jelas", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Baris lirik ke-3 yang sangat jelas", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Baris lirik ke-7 yang sangat jelas", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Baris lirik ke-1 yang sangat jelas", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `SyncedLyricsView defaults to 5 lines and toggles to all lines cleanly on light and dark backgrounds`() {
        composeTestRule.setContent {
            MyApplicationTheme {
                SyncedLyricsView(
                    track = sampleTrack,
                    lyrics = tenSyncedLines,
                    activeLyricIndex = 4,
                    onSeekTo = {},
                    onClose = {},
                    backgroundColor = Color(0xFFFFFFFF) // light background adaptive polarity
                )
            }
        }

        composeTestRule.onNodeWithTag("synced_lyrics_screen").assertIsDisplayed()
        composeTestRule.onNodeWithText("Baris 3–7 dari 10").assertIsDisplayed()
        composeTestRule.onNodeWithText("Baris lirik ke-5 yang sangat jelas").assertIsDisplayed()
        composeTestRule.onNodeWithText("Baris lirik ke-1 yang sangat jelas").assertDoesNotExist()

        composeTestRule.onNodeWithTag("lyrics_window_mode_toggle_btn").performClick()
        composeTestRule.onNodeWithText("Menampilkan semua 10 baris").assertIsDisplayed()
        composeTestRule.onNodeWithText("Mode 5 Baris").assertIsDisplayed()
    }
}
