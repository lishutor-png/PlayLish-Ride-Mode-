package com.example.data.model

import java.util.regex.Pattern

data class LyricLine(
    val timestampMs: Long,
    val text: String,
    val isSynced: Boolean = true
)

object LyricsParser {
    private val TIME_TAG_PATTERN = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]")
    private val META_TAG_PATTERN = Pattern.compile("^\\[(ti|ar|al|au|by|offset|re|ve|length):.*\\]$", Pattern.CASE_INSENSITIVE)

    fun parse(rawLrc: String?): List<LyricLine> {
        if (rawLrc.isNullOrBlank()) return emptyList()

        val cleanedRaw = rawLrc.removePrefix("\uFEFF")
        val lines = cleanedRaw.lines()
        val syncedList = mutableListOf<LyricLine>()

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || META_TAG_PATTERN.matcher(trimmed).matches()) continue

            val matcher = TIME_TAG_PATTERN.matcher(trimmed)
            val timestamps = mutableListOf<Long>()
            var lastMatchEnd = 0
            while (matcher.find()) {
                val minutes = matcher.group(1)?.toLongOrNull() ?: 0L
                val seconds = matcher.group(2)?.toLongOrNull() ?: 0L
                val millisPart = matcher.group(3)
                val millis = when {
                    millisPart == null -> 0L
                    millisPart.length == 1 -> millisPart.toLong() * 100
                    millisPart.length == 2 -> millisPart.toLong() * 10
                    else -> millisPart.take(3).toLong()
                }
                timestamps.add((minutes * 60 + seconds) * 1000 + millis)
                lastMatchEnd = matcher.end()
            }

            if (timestamps.isNotEmpty()) {
                val lyricText = trimmed.substring(lastMatchEnd).trim()
                for (ts in timestamps) {
                    syncedList.add(LyricLine(ts, lyricText, isSynced = true))
                }
            }
        }

        if (syncedList.isNotEmpty()) {
            return syncedList.sortedBy { it.timestampMs }
        }

        // Plain-text lyrics without timestamps: preserve original order without fake sync timestamps
        val plainList = mutableListOf<LyricLine>()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isNotEmpty() && !META_TAG_PATTERN.matcher(trimmed).matches()) {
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
