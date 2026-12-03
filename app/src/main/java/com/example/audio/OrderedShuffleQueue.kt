package com.example.audio

import com.example.data.model.Track
import kotlin.random.Random

class OrderedShuffleQueue {

    // Maps trackId -> 1-based order position in current playback sequence
    private val _orderIndexMap = mutableMapOf<String, Int>()
    val orderIndexMap: Map<String, Int> get() = _orderIndexMap

    // Ordered list of trackIds to be played
    private val _playbackSequence = mutableListOf<String>()
    val playbackSequence: List<String> get() = _playbackSequence

    var isShuffleActive: Boolean = false
        private set

    var currentSequencePosition: Int = 0 // 0-based index into _playbackSequence
        private set

    /**
     * Initializes or re-synchronizes the queue with the provided playlist.
     * If shuffle is off, order matches original playlist index (1, 2, 3, ...).
     * If shuffle is on and a shuffled queue already exists, reconciles without reshuffling.
     * Only creates a new shuffle order when enabling shuffle from an unshuffled/empty state.
     */
    fun setupQueue(tracks: List<Track>, shuffle: Boolean, keepCurrentTrackId: String? = null) {
        val uniqueTracks = tracks.distinctBy { it.id }
        if (uniqueTracks.isEmpty()) {
            isShuffleActive = shuffle
            _orderIndexMap.clear()
            _playbackSequence.clear()
            currentSequencePosition = 0
            return
        }

        if (!shuffle) {
            isShuffleActive = false
            _orderIndexMap.clear()
            _playbackSequence.clear()
            // Natural order
            uniqueTracks.forEachIndexed { index, track ->
                _orderIndexMap[track.id] = index + 1
                _playbackSequence.add(track.id)
            }
            currentSequencePosition = if (keepCurrentTrackId != null) {
                _playbackSequence.indexOf(keepCurrentTrackId).coerceAtLeast(0)
            } else 0
        } else {
            // If shuffle queue already exists for this active session/restored state, DO NOT reshuffle!
            if (isShuffleActive && _playbackSequence.isNotEmpty()) {
                reconcileTracks(uniqueTracks, keepCurrentTrackId)
            } else {
                val previousFirstId = _playbackSequence.firstOrNull() ?: uniqueTracks.firstOrNull()?.id
                isShuffleActive = true
                _orderIndexMap.clear()
                _playbackSequence.clear()
                reshuffle(uniqueTracks, keepCurrentTrackId, forceDifferentFromTrackId = previousFirstId)
            }
        }
    }

    /**
     * Restores a previously persisted queue order and active sequence position without reshuffling.
     */
    fun restoreQueue(sequence: List<String>, activePosition: Int, shuffle: Boolean) {
        isShuffleActive = shuffle
        _playbackSequence.clear()
        _playbackSequence.addAll(sequence.distinct())
        _orderIndexMap.clear()
        _playbackSequence.forEachIndexed { index, trackId ->
            _orderIndexMap[trackId] = index + 1
        }
        currentSequencePosition = if (_playbackSequence.isEmpty()) {
            0
        } else {
            activePosition.coerceIn(0, _playbackSequence.lastIndex)
        }
    }

    /**
     * Safely reconciles the existing queue when tracks are added or removed,
     * WITHOUT altering or re-randomizing the existing playback sequence.
     */
    fun reconcileTracks(tracks: List<Track>, currentTrackId: String? = null) {
        val uniqueTracks = tracks.distinctBy { it.id }
        if (uniqueTracks.isEmpty()) {
            _orderIndexMap.clear()
            _playbackSequence.clear()
            currentSequencePosition = 0
            return
        }

        if (!isShuffleActive) {
            _orderIndexMap.clear()
            _playbackSequence.clear()
            uniqueTracks.forEachIndexed { index, track ->
                _orderIndexMap[track.id] = index + 1
                _playbackSequence.add(track.id)
            }
            currentSequencePosition = if (currentTrackId != null) {
                _playbackSequence.indexOf(currentTrackId).coerceAtLeast(0)
            } else {
                currentSequencePosition.coerceIn(0, _playbackSequence.lastIndex)
            }
            return
        }

        if (_playbackSequence.isEmpty()) {
            reshuffle(uniqueTracks, currentTrackId)
            return
        }

        val validIdSet = uniqueTracks.map { it.id }.toSet()

        // Fast path: if the existing sequence already matches the exact unique track set (no duplicates), do nothing!
        if (_playbackSequence.size == uniqueTracks.size &&
            _playbackSequence.distinct().size == _playbackSequence.size &&
            _playbackSequence.all { it in validIdSet }
        ) {
            if (currentTrackId != null) {
                val idx = _playbackSequence.indexOf(currentTrackId)
                if (idx != -1) {
                    currentSequencePosition = idx
                }
            }
            return
        }

        // Remove deleted tracks while keeping relative order of existing tracks intact
        val preserved = _playbackSequence.filter { it in validIdSet }.distinct().toMutableList()
        val preservedSet = preserved.toSet()

        // Find newly added tracks
        val newlyAddedIds = uniqueTracks.map { it.id }.filter { it !in preservedSet }

        // Keep track of where the active song is before inserting
        var activeIdx = if (currentTrackId != null) {
            preserved.indexOf(currentTrackId)
        } else {
            currentSequencePosition.coerceIn(0, (preserved.size - 1).coerceAtLeast(0))
        }
        if (activeIdx < 0) activeIdx = 0

        if (newlyAddedIds.isNotEmpty()) {
            val rng = Random(System.nanoTime())
            for (newId in newlyAddedIds) {
                // Insert safely into the upcoming queue after the current song so current/previous order is untouched
                val minInsertIdx = if (preserved.isEmpty()) 0 else (activeIdx + 1).coerceAtMost(preserved.size)
                val insertIdx = if (minInsertIdx >= preserved.size) {
                    preserved.size
                } else {
                    rng.nextInt(minInsertIdx, preserved.size + 1)
                }
                preserved.add(insertIdx, newId)
            }
        }

        _playbackSequence.clear()
        _playbackSequence.addAll(preserved)

        _orderIndexMap.clear()
        _playbackSequence.forEachIndexed { index, trackId ->
            _orderIndexMap[trackId] = index + 1
        }

        currentSequencePosition = if (currentTrackId != null) {
            val idx = _playbackSequence.indexOf(currentTrackId)
            if (idx != -1) idx else activeIdx.coerceIn(0, (_playbackSequence.size - 1).coerceAtLeast(0))
        } else {
            activeIdx.coerceIn(0, (_playbackSequence.size - 1).coerceAtLeast(0))
        }
    }

    /**
     * Re-shuffles all tracks completely and assigns new 1-based sequence numbers (#1, #2, #3, ...).
     * All tracks (including track #1 and any currently playing track) are randomized fairly.
     * Position #1 is guaranteed to change when there are >= 2 tracks.
     */
    fun reshuffle(
        tracks: List<Track>,
        currentTrackId: String? = null,
        forceDifferentFromTrackId: String? = null
    ) {
        val uniqueTracks = tracks.distinctBy { it.id }
        if (uniqueTracks.isEmpty()) return

        isShuffleActive = true

        // Capture previous #1 track to ensure position #1 actually changes
        val previousFirstId = forceDifferentFromTrackId ?: _playbackSequence.firstOrNull()

        _orderIndexMap.clear()
        _playbackSequence.clear()

        val trackIds = uniqueTracks.map { it.id }.toMutableList()

        if (trackIds.size > 1) {
            val rng = Random(System.nanoTime())
            trackIds.shuffle(rng)

            // If by chance the track at index 0 is still the same as the previous #1 track,
            // swap it with a random position from 1 until size - 1 so #1 always changes!
            if (previousFirstId != null && trackIds.first() == previousFirstId) {
                val swapIndex = rng.nextInt(1, trackIds.size)
                val temp = trackIds[0]
                trackIds[0] = trackIds[swapIndex]
                trackIds[swapIndex] = temp
            }
        }

        _playbackSequence.addAll(trackIds)

        // Keep current playing track's position in sync with its new spot in the queue
        currentSequencePosition = if (currentTrackId != null) {
            val idx = _playbackSequence.indexOf(currentTrackId)
            if (idx != -1) idx else 0
        } else {
            0
        }

        // Assign 1-based order badge to every song
        _playbackSequence.forEachIndexed { index, trackId ->
            _orderIndexMap[trackId] = index + 1
        }
    }

    fun getOrderBadge(trackId: String): Int {
        return _orderIndexMap[trackId] ?: 1
    }

    fun getCurrentTrackId(): String? {
        if (_playbackSequence.isEmpty() || currentSequencePosition !in _playbackSequence.indices) {
            return null
        }
        return _playbackSequence[currentSequencePosition]
    }

    fun getNextTrackId(repeatAll: Boolean = true): String? {
        if (_playbackSequence.isEmpty()) return null
        val nextPos = currentSequencePosition + 1
        return if (nextPos < _playbackSequence.size) {
            _playbackSequence[nextPos]
        } else if (repeatAll) {
            _playbackSequence.firstOrNull()
        } else null
    }

    fun getPreviousTrackId(repeatAll: Boolean = true): String? {
        if (_playbackSequence.isEmpty()) return null
        val prevPos = currentSequencePosition - 1
        return if (prevPos >= 0) {
            _playbackSequence[prevPos]
        } else if (repeatAll) {
            _playbackSequence.lastOrNull()
        } else {
            _playbackSequence.firstOrNull()
        }
    }

    fun moveToNext(repeatAll: Boolean = true): String? {
        val nextId = getNextTrackId(repeatAll)
        if (nextId != null) {
            currentSequencePosition = _playbackSequence.indexOf(nextId)
        }
        return nextId
    }

    fun moveToPrevious(repeatAll: Boolean = true): String? {
        val prevId = getPreviousTrackId(repeatAll)
        if (prevId != null) {
            currentSequencePosition = _playbackSequence.indexOf(prevId)
        }
        return prevId
    }

    fun moveToTrack(trackId: String) {
        val idx = _playbackSequence.indexOf(trackId)
        if (idx != -1) {
            currentSequencePosition = idx
        }
    }
}
