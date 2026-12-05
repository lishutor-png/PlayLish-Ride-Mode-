package com.example.data.model

import java.util.regex.Pattern

data class LyricLine(
    val timestampMs: Long,
    val text: String,
    val isSynced: Boolean = true
)

object LyricsParser {
    private val LRC_PATTERN = Pattern.compile("\\[(\\d{2}):(\\d{2})(?:\\.(\\d{1,3}))?\\](.*)")

    fun parse(rawLrc: String?): List<LyricLine> {
        if (rawLrc.isNullOrBlank()) return emptyList()

        val lines = rawLrc.lines()
        val syncedList = mutableListOf<LyricLine>()

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            val matcher = LRC_PATTERN.matcher(trimmed)
            if (matcher.matches()) {
                val minutes = matcher.group(1)?.toLongOrNull() ?: 0L
                val seconds = matcher.group(2)?.toLongOrNull() ?: 0L
                val millisPart = matcher.group(3)
                val millis = when {
                    millisPart == null -> 0L
                    millisPart.length == 1 -> millisPart.toLong() * 100
                    millisPart.length == 2 -> millisPart.toLong() * 10
                    else -> millisPart.take(3).toLong()
                }

                val totalMs = (minutes * 60 + seconds) * 1000 + millis
                val lyricText = matcher.group(4)?.trim() ?: ""
                syncedList.add(LyricLine(totalMs, lyricText, isSynced = true))
            }
        }

        if (syncedList.isNotEmpty()) {
            return syncedList.sortedBy { it.timestampMs }
        }

        // Plain-text lyrics without timestamps: preserve original order without fake sync timestamps
        val plainList = mutableListOf<LyricLine>()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isNotEmpty()) {
                plainList.add(LyricLine(timestampMs = -1L, text = trimmed, isSynced = false))
            }
        }
        return plainList
    }

    fun isSynced(lyrics: List<LyricLine>): Boolean {
        return lyrics.any { it.isSynced && it.timestampMs >= 0L }
    }

    fun findActiveIndex(lyrics: List<LyricLine>, currentMs: Long): Int {
        if (lyrics.isEmpty() || !isSynced(lyrics)) return -1
        var activeIndex = -1
        for (i in lyrics.indices) {
            val line = lyrics[i]
            if (!line.isSynced || line.timestampMs < 0L) continue
            if (line.timestampMs <= currentMs) {
                activeIndex = i
            } else {
                break
            }
        }
        return activeIndex
    }
}
