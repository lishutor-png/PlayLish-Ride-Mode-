package com.example

import com.example.audio.AcousticFingerprintEngine
import com.example.audio.AudioDuplicateDetector
import com.example.audio.OrderedShuffleQueue
import com.example.data.model.LyricsParser
import com.example.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import kotlin.math.sin

class ExampleUnitTest {

    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun `ordered shuffle assigns sequential order badges`() {
        val queue = OrderedShuffleQueue()
        val dummyTracks = listOf(
            Track(id = "1", title = "Track 1", artist = "Artist", album = "Album", durationMs = 100000L),
            Track(id = "2", title = "Track 2", artist = "Artist", album = "Album", durationMs = 100000L),
            Track(id = "3", title = "Track 3", artist = "Artist", album = "Album", durationMs = 100000L)
        )

        // Enable shuffle
        queue.setupQueue(dummyTracks, shuffle = true)
        assertTrue(queue.isShuffleActive)

        // Every track must have a badge between 1 and 3
        val badges = dummyTracks.map { queue.getOrderBadge(it.id) }.sorted()
        assertEquals(listOf(1, 2, 3), badges)
    }

    @Test
    fun `lyrics parser extracts timestamps and finds active index`() {
        val sampleLrc = """
            [00:05.00]Line 1
            [00:15.50]Line 2
            [00:30.00]Line 3
        """.trimIndent()

        val parsed = LyricsParser.parse(sampleLrc)
        assertEquals(3, parsed.size)
        assertEquals(5000L, parsed[0].timestampMs)
        assertEquals("Line 1", parsed[0].text)

        val activeIndex = LyricsParser.findActiveIndex(parsed, 16000L)
        assertEquals(1, activeIndex)
    }

    @Test
    fun `playlist sorting orders correctly by name and track count`() {
        val p1 = com.example.data.model.Playlist(id = "1", name = "Zebra", trackIds = listOf("t1", "t2"))
        val p2 = com.example.data.model.Playlist(id = "2", name = "Alpha", trackIds = listOf("t1", "t2", "t3"))
        val p3 = com.example.data.model.Playlist(id = "3", name = "Beta", trackIds = listOf("t1"))

        val list = listOf(p1, p2, p3)

        val sortedByNameAsc = list.sortedBy { it.name.lowercase() }
        assertEquals(listOf("Alpha", "Beta", "Zebra"), sortedByNameAsc.map { it.name })

        val sortedByCountDesc = list.sortedByDescending { it.trackIds.size }
        assertEquals(listOf(3, 2, 1), sortedByCountDesc.map { it.trackIds.size })
    }

    @Test
    fun `track sorting orders correctly by title and duration`() {
        val t1 = Track(id = "1", title = "Charlie", artist = "Artist", album = "Album", durationMs = 300000L)
        val t2 = Track(id = "2", title = "Alpha", artist = "Artist", album = "Album", durationMs = 120000L)
        val t3 = Track(id = "3", title = "Bravo", artist = "Artist", album = "Album", durationMs = 240000L)

        val list = listOf(t1, t2, t3)

        val sortedByTitle = list.sortedBy { it.title.lowercase() }
        assertEquals(listOf("Alpha", "Bravo", "Charlie"), sortedByTitle.map { it.title })

        val sortedByDurationDesc = list.sortedByDescending { it.durationMs }
        assertEquals(listOf(300000L, 240000L, 120000L), sortedByDurationDesc.map { it.durationMs })
    }

    @Test
    fun `natural queue maintains strict sequential order when shuffle is false`() {
        val queue = OrderedShuffleQueue()
        val dummyTracks = listOf(
            Track(id = "track_a", title = "Song A", artist = "Artist", album = "Album", durationMs = 100000L),
            Track(id = "track_b", title = "Song B", artist = "Artist", album = "Album", durationMs = 100000L),
            Track(id = "track_c", title = "Song C", artist = "Artist", album = "Album", durationMs = 100000L)
        )

        // Setup queue with shuffle = false
        queue.setupQueue(dummyTracks, shuffle = false)
        assertEquals(false, queue.isShuffleActive)

        // First track is 1, second is 2, third is 3
        assertEquals(1, queue.getOrderBadge("track_a"))
        assertEquals(2, queue.getOrderBadge("track_b"))
        assertEquals(3, queue.getOrderBadge("track_c"))

        // Sequential advancement
        assertEquals("track_b", queue.moveToNext(repeatAll = true))
        assertEquals("track_c", queue.moveToNext(repeatAll = true))
        assertEquals("track_a", queue.moveToNext(repeatAll = true)) // loops to first
    }

    @Test
    fun `reshuffle assigns order badges to all tracks and varies position 1`() {
        val queue = OrderedShuffleQueue()
        val dummyTracks = (1..10).map {
            Track(id = "track_$it", title = "Song $it", artist = "Artist", album = "Album", durationMs = 100000L)
        }

        // Setup with shuffle enabled, passing track_1 as initial
        queue.setupQueue(dummyTracks, shuffle = true, keepCurrentTrackId = "track_1")
        assertEquals(true, queue.isShuffleActive)

        // All 10 badges 1..10 must be uniquely assigned
        val allBadges = dummyTracks.map { queue.getOrderBadge(it.id) }.sorted()
        assertEquals((1..10).toList(), allBadges)

        // Record the first track in the sequence
        val firstTrackBefore = queue.playbackSequence.first()

        // Reshuffle with forceDifferentFromTrackId
        queue.reshuffle(dummyTracks, currentTrackId = "track_1", forceDifferentFromTrackId = firstTrackBefore)
        val firstTrackAfter = queue.playbackSequence.first()

        // Position #1 must have changed to a different track
        org.junit.Assert.assertNotEquals(firstTrackBefore, firstTrackAfter)

        // All 10 badges must still be uniquely assigned
        val allBadgesAfter = dummyTracks.map { queue.getOrderBadge(it.id) }.sorted()
        assertEquals((1..10).toList(), allBadgesAfter)
    }

    @Test
    fun `per-tab queues operate independently without cross contamination`() {
        val allTracks = (1..6).map {
            Track(id = "track_$it", title = "All Song $it", artist = "Artist", album = "Album", durationMs = 100000L)
        }
        val favoriteTracks = listOf(allTracks[0], allTracks[2]) // track_1 and track_3

        val allQueue = OrderedShuffleQueue()
        val favQueue = OrderedShuffleQueue()

        // 1. All Tracks in natural order (shuffle off)
        allQueue.setupQueue(allTracks, shuffle = false)
        assertEquals(false, allQueue.isShuffleActive)
        assertEquals(1, allQueue.getOrderBadge("track_1"))
        assertEquals(2, allQueue.getOrderBadge("track_2"))

        // 2. Favorites has shuffle enabled independently
        favQueue.setupQueue(favoriteTracks, shuffle = true)
        assertEquals(true, favQueue.isShuffleActive)
        assertEquals(2, favQueue.playbackSequence.size)
        // All tracks queue remains unmodified and shuffle off
        assertEquals(false, allQueue.isShuffleActive)
        assertEquals(6, allQueue.playbackSequence.size)

        // 3. Advancing favorites queue only cycles favorites
        val nextInFav = favQueue.moveToNext(repeatAll = true)
        assertTrue(nextInFav == "track_1" || nextInFav == "track_3")

        // 4. All tracks queue still sequential
        assertEquals("track_2", allQueue.moveToNext(repeatAll = true))
    }

    @Test
    fun `loudness normalization formula produces correct safe gain range`() {
        val targetLufs = -14.0f
        val trackGainDb = -2.0f
        val lufsDelta = (-14.0f) - targetLufs
        val totalGainDb = (trackGainDb + lufsDelta).coerceIn(-9.0f, 6.0f)
        val multiplier = Math.pow(10.0, totalGainDb / 20.0).toFloat().coerceIn(0.4f, 1.4f)

        // -2.0 dB gain -> multiplier should be ~0.794
        assertTrue(multiplier in 0.78f..0.82f)
    }

    @Test
    fun `setupQueue does not reshuffle when shuffle queue is already active`() {
        val queue = OrderedShuffleQueue()
        val tracks = (1..8).map {
            Track(id = "t_$it", title = "Song $it", artist = "Artist", album = "Album", durationMs = 100000L)
        }

        queue.setupQueue(tracks, shuffle = true, keepCurrentTrackId = "t_1")
        val initialSequence = queue.playbackSequence.toList()
        val initialMap = queue.orderIndexMap.toMap()

        // Calling setupQueue again with shuffle = true (simulating UI refresh / re-sync / lifecycle return)
        queue.setupQueue(tracks, shuffle = true, keepCurrentTrackId = "t_3")

        assertEquals(initialSequence, queue.playbackSequence)
        assertEquals(initialMap, queue.orderIndexMap)
        assertEquals("t_3", queue.getCurrentTrackId())
    }

    @Test
    fun `restoreQueue preserves persisted shuffle order and active position across restarts`() {
        val persistedSequence = listOf("t_5", "t_2", "t_8", "t_1", "t_4")
        val queue = OrderedShuffleQueue()

        queue.restoreQueue(
            sequence = persistedSequence,
            activePosition = 2, // t_8
            shuffle = true
        )

        assertTrue(queue.isShuffleActive)
        assertEquals(persistedSequence, queue.playbackSequence)
        assertEquals(2, queue.currentSequencePosition)
        assertEquals("t_8", queue.getCurrentTrackId())
        assertEquals("t_1", queue.moveToNext(repeatAll = true))
        assertEquals("t_8", queue.moveToPrevious(repeatAll = true))
        assertEquals("t_2", queue.moveToPrevious(repeatAll = true))
    }

    @Test
    fun `reconcileTracks inserts new track safely and deletes removed track without reshuffling existing order`() {
        val queue = OrderedShuffleQueue()
        val initialSequence = listOf("t_4", "t_1", "t_3", "t_2")
        queue.restoreQueue(sequence = initialSequence, activePosition = 1, shuffle = true) // active = t_1

        // Delete t_3 and add t_5
        val updatedTracks = listOf(
            Track(id = "t_1", title = "1", artist = "A", album = "B", durationMs = 1000L),
            Track(id = "t_2", title = "2", artist = "A", album = "B", durationMs = 1000L),
            Track(id = "t_4", title = "4", artist = "A", album = "B", durationMs = 1000L),
            Track(id = "t_5", title = "5", artist = "A", album = "B", durationMs = 1000L)
        )

        queue.reconcileTracks(updatedTracks, currentTrackId = "t_1")

        // Relative order of remaining tracks (t_4, t_1, t_2) must stay unchanged
        val existingRelativeOrder = queue.playbackSequence.filter { it != "t_5" }
        assertEquals(listOf("t_4", "t_1", "t_2"), existingRelativeOrder)
        // New track must be present in the upcoming part after current track t_1
        assertTrue(queue.playbackSequence.contains("t_5"))
        assertTrue(queue.playbackSequence.indexOf("t_5") > queue.playbackSequence.indexOf("t_1"))
        assertEquals("t_1", queue.getCurrentTrackId())
    }

    @Test
    fun `shuffle previous and next respect repeatAll flag`() {
        val queue = OrderedShuffleQueue()
        queue.restoreQueue(
            sequence = listOf("t_2", "t_1", "t_3"),
            activePosition = 0,
            shuffle = true
        )

        // At index 0 with repeatAll = false, previous stays at first item in queue
        assertEquals("t_2", queue.moveToPrevious(repeatAll = false))
        // With repeatAll = true, previous wraps around to last item
        assertEquals("t_3", queue.moveToPrevious(repeatAll = true))
        // Forward follows exact sequence
        assertEquals("t_2", queue.moveToNext(repeatAll = true))
        assertEquals("t_1", queue.moveToNext(repeatAll = true))
        assertEquals("t_3", queue.moveToNext(repeatAll = true))
        // End of sequence with repeatAll = false returns null
        assertEquals(null, queue.moveToNext(repeatAll = false))
    }

    @Test
    fun `streaming sha256 detects identical byte payloads regardless of filename and differentiates modified content`() {
        val payloadA = ByteArray(150_000) { i -> ((i * 31 + 7) % 251).toByte() }
        val payloadACopy = payloadA.copyOf()
        val payloadDifferent = payloadA.copyOf().also { it[75_000] = (it[75_000].toInt() xor 0xFF).toByte() }

        val hashA = AudioDuplicateDetector.sha256FromStream(ByteArrayInputStream(payloadA))
        val hashACopy = AudioDuplicateDetector.sha256FromStream(ByteArrayInputStream(payloadACopy))
        val hashDifferent = AudioDuplicateDetector.sha256FromStream(ByteArrayInputStream(payloadDifferent))

        assertEquals(hashA.sha256Hex, hashACopy.sha256Hex)
        assertEquals(150_000L, hashA.byteCount)
        assertNotEquals(hashA.sha256Hex, hashDifferent.sha256Hex)
    }

    @Test
    fun `acoustic fingerprint matches same audio recording across volume and offset shifts without false positives`() {
        val sampleRate = 8000
        val totalSamples = sampleRate * 5 // 5 seconds
        // Rich time-varying melody A (chirp + chords)
        val songA = FloatArray(totalSamples) { i ->
            val t = i / sampleRate.toFloat()
            val noteFreq = when {
                t < 1.2f -> 440f
                t < 2.4f -> 554.37f
                t < 3.6f -> 659.25f
                else -> 880f
            }
            (0.45 * sin(2.0 * Math.PI * noteFreq * t) +
                0.25 * sin(2.0 * Math.PI * (noteFreq * 1.5) * t) +
                0.15 * sin(2.0 * Math.PI * (noteFreq * 2.0) * t) * (0.5 + 0.5 * sin(2.0 * Math.PI * 3.0 * t))).toFloat()
        }

        // Same melody scaled to 70% volume and shifted by 256ms (~2048 samples)
        val shift = 2048
        val songAReencoded = FloatArray(totalSamples) { i ->
            if (i < shift) 0f else songA[i - shift] * 0.7f
        }

        // Completely different progression song B
        val songB = FloatArray(totalSamples) { i ->
            val t = i / sampleRate.toFloat()
            val noteFreq = when {
                t < 1.0f -> 311.13f
                t < 2.0f -> 740.0f
                t < 3.2f -> 466.16f
                else -> 587.33f
            }
            (0.45 * sin(2.0 * Math.PI * noteFreq * t) +
                0.25 * sin(2.0 * Math.PI * (noteFreq * 1.25) * t) +
                0.15 * sin(2.0 * Math.PI * 1200.0 * t) * (0.5 + 0.5 * sin(2.0 * Math.PI * 5.0 * t))).toFloat()
        }

        val fpA = AcousticFingerprintEngine.computeFingerprintFromMono8kPcm(songA)
        val fpAReencoded = AcousticFingerprintEngine.computeFingerprintFromMono8kPcm(songAReencoded)
        val fpB = AcousticFingerprintEngine.computeFingerprintFromMono8kPcm(songB)

        assertTrue(fpA != null && fpAReencoded != null && fpB != null)
        assertTrue(
            AcousticFingerprintEngine.isAcousticMatch(
                signatureA = fpA,
                signatureB = fpAReencoded,
                durationMsA = 180_000L,
                durationMsB = 181_000L
            )
        )
        assertFalse(
            AcousticFingerprintEngine.isAcousticMatch(
                signatureA = fpA,
                signatureB = fpB,
                durationMsA = 180_000L,
                durationMsB = 180_000L
            )
        )
        // Vastly different duration must also never false-match
        assertFalse(
            AcousticFingerprintEngine.isAcousticMatch(
                signatureA = fpA,
                signatureB = fpAReencoded,
                durationMsA = 180_000L,
                durationMsB = 240_000L
            )
        )

        // Silent PCM must return null to avoid matching silent/blank tracks
        val silence = FloatArray(totalSamples) { 0f }
        assertNull(AcousticFingerprintEngine.computeFingerprintFromMono8kPcm(silence))
    }

    @Test
    fun `ordered shuffle queue prevents duplicate track entries in playback sequence`() {
        val queue = OrderedShuffleQueue()
        val tracksWithDuplicateIds = listOf(
            Track(id = "t_1", title = "Song 1", artist = "A", album = "X", durationMs = 1000L),
            Track(id = "t_2", title = "Song 2", artist = "A", album = "X", durationMs = 1000L),
            Track(id = "t_1", title = "Song 1 Copy", artist = "B", album = "Y", durationMs = 1000L),
            Track(id = "t_3", title = "Song 3", artist = "A", album = "X", durationMs = 1000L)
        )

        queue.setupQueue(tracksWithDuplicateIds, shuffle = true, keepCurrentTrackId = "t_1")
        assertEquals(3, queue.playbackSequence.size)
        assertEquals(listOf("t_1", "t_2", "t_3"), queue.playbackSequence.sorted())
    }

    @Test
    fun `clearing queue resets playback state cleanly and supports re-importing tracks`() {
        val queue = OrderedShuffleQueue()
        val initialTracks = listOf(
            Track(id = "t_1", title = "Song 1", artist = "A", album = "X", durationMs = 1000L),
            Track(id = "t_2", title = "Song 2", artist = "A", album = "X", durationMs = 1000L),
            Track(id = "t_3", title = "Song 3", artist = "A", album = "X", durationMs = 1000L)
        )
        queue.setupQueue(initialTracks, shuffle = true, keepCurrentTrackId = "t_2")
        assertEquals(3, queue.playbackSequence.size)
        assertEquals("t_2", queue.getCurrentTrackId())

        // Clear all tracks while keeping shuffle preference
        queue.setupQueue(emptyList(), shuffle = true)
        assertTrue(queue.playbackSequence.isEmpty())
        assertTrue(queue.orderIndexMap.isEmpty())
        assertNull(queue.getCurrentTrackId())
        assertNull(queue.moveToNext(repeatAll = true))
        assertNull(queue.moveToPrevious(repeatAll = true))

        // Re-scan / re-import new tracks after collection clear
        val rescannedTracks = listOf(
            Track(id = "t_1", title = "Song 1", artist = "A", album = "X", durationMs = 1000L),
            Track(id = "t_4", title = "Song 4", artist = "B", album = "Y", durationMs = 2000L)
        )
        queue.setupQueue(rescannedTracks, shuffle = true)
        assertEquals(2, queue.playbackSequence.size)
        assertEquals(listOf(1, 2), rescannedTracks.map { queue.getOrderBadge(it.id) }.sorted())
    }
}

