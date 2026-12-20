package com.example.data.model

enum class TrackSortOption(val displayName: String) {
    DEFAULT("Bawaan"),
    TITLE_ASC("Judul A-Z"),
    TITLE_DESC("Judul Z-A"),
    DATE_NEWEST("Terbaru Ditambahkan"),
    DATE_OLDEST("Terlama Ditambahkan"),
    ARTIST_ASC("Artis A-Z"),
    DURATION_DESC("Durasi Terlama"),
    DURATION_ASC("Durasi Tercepat"),
    SHUFFLE_ORDER("Urutan Acak #")
}

fun sortTracksList(
    tracks: List<Track>,
    sortOption: TrackSortOption,
    isShuffleEnabled: Boolean = false,
    shuffleOrderMap: Map<String, Int> = emptyMap()
): List<Track> {
    if (tracks.isEmpty()) return tracks
    return when (sortOption) {
        TrackSortOption.DEFAULT -> tracks
        TrackSortOption.TITLE_ASC -> tracks.sortedBy { it.title.lowercase() }
        TrackSortOption.TITLE_DESC -> tracks.sortedByDescending { it.title.lowercase() }
        TrackSortOption.DATE_NEWEST -> {
            if (tracks.all { it.addedAtEpochMs == 0L }) {
                tracks.asReversed()
            } else {
                tracks.withIndex()
                    .sortedWith(compareByDescending<IndexedValue<Track>> { it.value.addedAtEpochMs }.thenByDescending { it.index })
                    .map { it.value }
            }
        }
        TrackSortOption.DATE_OLDEST -> {
            if (tracks.all { it.addedAtEpochMs == 0L }) {
                tracks
            } else {
                tracks.withIndex()
                    .sortedWith(compareBy<IndexedValue<Track>> { it.value.addedAtEpochMs }.thenBy { it.index })
                    .map { it.value }
            }
        }
        TrackSortOption.ARTIST_ASC -> tracks.sortedBy { it.artist.lowercase() }
        TrackSortOption.DURATION_DESC -> tracks.sortedByDescending { it.durationMs }
        TrackSortOption.DURATION_ASC -> tracks.sortedBy { it.durationMs }
        TrackSortOption.SHUFFLE_ORDER -> {
            if (isShuffleEnabled && shuffleOrderMap.isNotEmpty()) {
                tracks.sortedBy { shuffleOrderMap[it.id] ?: Int.MAX_VALUE }
            } else {
                tracks
            }
        }
    }
}

enum class PlaylistSortOption(val displayName: String) {
    NAME_ASC("Nama A-Z"),
    NAME_DESC("Nama Z-A"),
    TRACKS_COUNT_DESC("Lagu Terbanyak"),
    DATE_NEWEST("Terbaru Dibuat"),
    DATE_OLDEST("Terlama Dibuat")
}
