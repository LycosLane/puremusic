package com.lycoslane.puremusic.core.audio

import com.lycoslane.puremusic.core.database.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QueueOperationsTest {

    private fun track(id: Long) = TrackEntity(
        id = id,
        filePath = "/music/$id.mp3",
        folderPath = "/music",
        fileSizeBytes = 1000L,
        lastModifiedMs = 1000L,
        title = "Track $id",
        artist = "Artist",
        albumArtist = "Artist",
        album = "Album",
        addedAtMs = 1000L
    )

    @Test
    fun advanceWithRepeat10ReinsertsFinishedTrackAt10thSlot() {
        val q = (1L..15L).map { track(it) }
        val (updated, nextIdx) = QueueOperations.advanceWithRepeatX(q, currentIndex = 0, repeatNextX = 10)
        assertEquals(0, nextIdx)
        assertEquals(2L, updated[0].id)
        assertEquals(1L, updated[9].id)
    }

    @Test
    fun advanceWithRepeatAllAppendsFinishedTrackToEnd() {
        val q = (1L..5L).map { track(it) }
        val (updated, nextIdx) = QueueOperations.advanceWithRepeatAll(q, currentIndex = 0)
        assertEquals(0, nextIdx)
        assertEquals(listOf(2L, 3L, 4L, 5L, 1L), updated.map { it.id })
    }

    @Test
    fun moveRandomFromWindowToNextStaysWithinWindow() {
        val q = (1L..25L).map { track(it) }
        val updated = QueueOperations.moveRandomFromWindowToNext(
            queue = q,
            currentIndex = 0,
            windowSize = 10,
            random = Random(42)
        )
        assertEquals(1L, updated[0].id)
        assertTrue(updated[1].id in 2L..11L)
    }

    @Test
    fun shuffleUpcomingKeepsPrefixAndChangesOrder() {
        val q = (1L..6L).map { track(it) }
        val updated = QueueOperations.shuffleUpcoming(q, currentIndex = 1, random = Random(123))
        assertEquals(listOf(1L, 2L), updated.take(2).map { it.id })
        assertEquals(setOf(3L, 4L, 5L, 6L), updated.drop(2).map { it.id }.toSet())
        assertNotEquals(listOf(3L, 4L, 5L, 6L), updated.drop(2).map { it.id })
    }

    @Test
    fun shuffleUpcomingWithTwoTracksAlwaysSwaps() {
        val q = (1L..3L).map { track(it) }
        val updated = QueueOperations.shuffleUpcoming(q, currentIndex = 0, random = Random(0))
        assertEquals(listOf(1L, 3L, 2L), updated.map { it.id })
    }
}
