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

    @Test
    fun moveSelectedItemsMovesContiguousAndNonContiguousUpAndDown() {
        val items = (1L..5L).map { QueueItem(uid = it * 10L, track = track(it)) }
        // Select uids 20 and 40, move up by 1
        val movedUp = QueueOperations.moveSelectedItems(items, setOf(20L, 40L), delta = -1)
        assertEquals(listOf(20L, 10L, 40L, 30L, 50L), movedUp.map { it.uid })

        // Select contiguous block (20, 30) at top? Test moving (10, 20) down by 1
        val movedDown = QueueOperations.moveSelectedItems(items, setOf(10L, 20L), delta = 1)
        assertEquals(listOf(30L, 10L, 20L, 40L, 50L), movedDown.map { it.uid })
    }

    @Test
    fun moveSelectedAfterCurrentPlacesSelectedRightAfterCurrentTrack() {
        val items = (1L..5L).map { QueueItem(uid = it, track = track(it)) }
        // Current index = 1 (uid 2), select uids 1 and 5
        val updated = QueueOperations.moveSelectedAfterCurrent(items, currentIndex = 1, selectedUids = setOf(1L, 5L))
        assertEquals(listOf(2L, 1L, 5L, 3L, 4L), updated.map { it.uid })
    }

    @Test
    fun previousWithRepeat5OnFirstTrackMovesFifthTrackToSpotOne() {
        val q = (1L..8L).map { track(it) }
        val (updated, prevIdx) = QueueOperations.previousWithRepeatX(q, currentIndex = 0, repeatNextX = 5)
        assertEquals(0, prevIdx)
        assertEquals(listOf(5L, 1L, 2L, 3L, 4L, 6L, 7L, 8L), updated.map { it.id })
    }

    @Test
    fun moveGroupToPositionPlacesDraggedAnchorFirstAndPreservesGroupOrder() {
        val items = (1L..5L).map { QueueItem(uid = it * 10L, track = track(it)) }

        // Single track drag down: uid 20 -> targetIndex 3
        val singleDown = QueueOperations.moveGroupToPosition(items, draggedUid = 20L, selectedUids = emptySet(), targetIndex = 3)
        assertEquals(listOf(10L, 30L, 40L, 20L, 50L), singleDown.map { it.uid })

        // Non-adjacent multi-select {20, 40}, dragging 40 UP to index 0 -> 40 first, then 20
        val multiUp = QueueOperations.moveGroupToPosition(items, draggedUid = 40L, selectedUids = setOf(20L, 40L), targetIndex = 0)
        assertEquals(listOf(40L, 20L, 10L, 30L, 50L), multiUp.map { it.uid })

        // Non-adjacent multi-select {10, 30, 50}, dragging 10 DOWN to index 2 -> 10 first, then 30, 50
        val multiDown = QueueOperations.moveGroupToPosition(items, draggedUid = 10L, selectedUids = setOf(10L, 30L, 50L), targetIndex = 2)
        assertEquals(listOf(20L, 40L, 10L, 30L, 50L), multiDown.map { it.uid })
    }

    @Test
    fun advanceWithRepeatAllAndRepeatXWrapFromLastIndexToZero() {
        val q = (1L..3L).map { track(it) }
        val (reorderedAll, nextAll) = QueueOperations.advanceWithRepeatAll(q, currentIndex = 2)
        assertEquals(0, nextAll)
        assertEquals(listOf(1L, 2L, 3L), reorderedAll.map { it.id })

        val (reorderedX, nextX) = QueueOperations.advanceWithRepeatX(q, currentIndex = 2, repeatNextX = 5)
        assertEquals(0, nextX)
        assertEquals(listOf(1L, 2L, 3L), reorderedX.map { it.id })
    }
}
