package com.example.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * Adaptive high-contrast color palette for all lyrics displays.
 * Automatically picks bright, crisp text on dark backgrounds (luminance < 0.5)
 * and dark, crisp text on light backgrounds (luminance >= 0.5).
 */
data class LyricsContrastPalette(
    val isDarkBackground: Boolean,
    val surfaceColor: Color,
    val borderColor: Color,
    val activeText: Color,
    val activeBg: Color,
    val activeBorder: Color,
    val activeBadgeBg: Color,
    val activeBadgeText: Color,
    val activeIndicator: Color,
    val upcomingText: Color,
    val pastText: Color,
    val staticText: Color,
    val secondaryText: Color,
    val titleText: Color,
    val chipBg: Color,
    val chipText: Color
) {
    companion object {
        const val DARK_LUMINANCE_THRESHOLD = 0.5f
        val DefaultDarkLyricsSurface = Color(0xFF0E1118)
        val DefaultLightLyricsSurface = Color(0xFFF6F7FA)

        fun forBackground(backgroundColor: Color): LyricsContrastPalette {
            val isDark = backgroundColor.luminance() < DARK_LUMINANCE_THRESHOLD
            return if (isDark) {
                LyricsContrastPalette(
                    isDarkBackground = true,
                    surfaceColor = backgroundColor,
                    borderColor = Color(0xFF343B4D),
                    activeText = Color(0xFFFFFFFF),
                    activeBg = Color(0x40FF6D00),
                    activeBorder = Color(0xE6FF8A2B),
                    activeBadgeBg = Color(0xFFFF6D00),
                    activeBadgeText = Color(0xFF0A0B0E),
                    activeIndicator = Color(0xFFFF9100),
                    upcomingText = Color(0xFFF5F7FA),
                    pastText = Color(0xFFD5DAE3),
                    staticText = Color(0xFFFFFFFF),
                    secondaryText = Color(0xFFD1D5DB),
                    titleText = Color(0xFFFF9E40),
                    chipBg = Color(0x33FF6D00),
                    chipText = Color(0xFFFFB74D)
                )
            } else {
                LyricsContrastPalette(
                    isDarkBackground = false,
                    surfaceColor = backgroundColor,
                    borderColor = Color(0xFFCBD2DE),
                    activeText = Color(0xFF0D0F14),
                    activeBg = Color(0x28E65100),
                    activeBorder = Color(0xFFD84315),
                    activeBadgeBg = Color(0xFFD84315),
                    activeBadgeText = Color(0xFFFFFFFF),
                    activeIndicator = Color(0xFFD84315),
                    upcomingText = Color(0xFF1A1F2B),
                    pastText = Color(0xFF3E4656),
                    staticText = Color(0xFF111318),
                    secondaryText = Color(0xFF3E4656),
                    titleText = Color(0xFFC43E00),
                    chipBg = Color(0x1FD84315),
                    chipText = Color(0xFFC43E00)
                )
            }
        }
    }
}

/**
 * Returns a focused window of up to [maxLines] (4-5) lyric line indices centered
 * around [activeIndex] when lyrics are synced, or the first [maxLines] lines otherwise.
 */
fun computeLyricsVisibleRange(
    totalCount: Int,
    activeIndex: Int,
    isSynced: Boolean,
    maxLines: Int = 5
): IntRange {
    if (totalCount <= 0) return IntRange.EMPTY
    val window = maxLines.coerceAtLeast(1)
    if (totalCount <= window) return 0 until totalCount
    if (!isSynced || activeIndex < 0) return 0 until window

    val clampedActive = activeIndex.coerceIn(0, totalCount - 1)
    val leadLines = (window - 1) / 2
    val start = (clampedActive - leadLines).coerceIn(0, totalCount - window)
    return start until (start + window)
}
