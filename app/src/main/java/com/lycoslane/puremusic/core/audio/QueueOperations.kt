package com.lycoslane.puremusic.core.audio

import com.lycoslane.puremusic.core.database.TrackEntity
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

data class QueueItem(
    val uid: Long,
    val track: TrackEntity
)

enum class QueueRepeatMode(val windowSize: Int) {
    OFF(0),
    NEXT_5(5),
    NEXT_10(10),
    NEXT_20(20),
    ALL(-1)
}

/**
 * Pure queue manipulation helpers for:
 * - Dynamic Shuffle within the next X upcoming tracks
 * - Repeat X (re-inserting the finished track X positions ahead in the queue)
 * - Repeat All (appending the finished track to the end of the queue without deleting entries)
 * - Shuffling upcoming tracks in the queue
 */
object QueueOperations {

    private val uidCounter = AtomicLong(1L)

    fun wrapTracks(tracks: List<TrackEntity>): List<QueueItem> =
        tracks.map { QueueItem(uid = uidCounter.getAndIncrement(), track = it) }

    fun <T> moveRandomFromWindowToNext(
        queue: List<T>,
        currentIndex: Int,
        windowSize: Int,
        random: Random = Random.Default
    ): List<T> {
        val nextSlot = currentIndex + 1
        if (nextSlot >= queue.lastIndex || windowSize <= 1) return queue
        val windowEnd = minOf(currentIndex + windowSize, queue.lastIndex)
        val pickedIndex = random.nextInt(nextSlot, windowEnd + 1)
        if (pickedIndex == nextSlot) return queue
        val mutable = queue.toMutableList()
        val picked = mutable.removeAt(pickedIndex)
        mutable.add(nextSlot, picked)
        return mutable
    }

    fun <T> advanceWithRepeatX(
        queue: List<T>,
        currentIndex: Int,
        repeatNextX: Int
    ): Pair<List<T>, Int> {
        if (queue.isEmpty() || currentIndex !in queue.indices) return queue to currentIndex
        if (repeatNextX <= 0) return queue to (currentIndex + 1)
        if (queue.size == 1) return queue to 0
        val wasLast = currentIndex == queue.lastIndex
        val mutable = queue.toMutableList()
        val finished = mutable.removeAt(currentIndex)
        val insertPos = (currentIndex + repeatNextX - 1).coerceIn(0, mutable.size)
        mutable.add(insertPos, finished)
        val nextIndex = if (wasLast && insertPos >= currentIndex) 0 else currentIndex.coerceAtMost(mutable.lastIndex)
        return mutable to nextIndex
    }

    fun <T> advanceWithRepeatAll(
        queue: List<T>,
        currentIndex: Int
    ): Pair<List<T>, Int> {
        if (queue.isEmpty() || currentIndex !in queue.indices) return queue to currentIndex
        if (queue.size == 1) return queue to 0
        val wasLast = currentIndex == queue.lastIndex
        val mutable = queue.toMutableList()
        val finished = mutable.removeAt(currentIndex)
        mutable.add(finished)
        val nextIndex = if (wasLast) 0 else currentIndex.coerceAtMost(mutable.lastIndex)
        return mutable to nextIndex
    }

    fun <T> previousWithRepeatX(
        queue: List<T>,
        currentIndex: Int,
        repeatNextX: Int
    ): Pair<List<T>, Int> {
        if (queue.isEmpty() || currentIndex !in queue.indices) return queue to currentIndex
        if (currentIndex > 0) return queue to (currentIndex - 1)
        if (repeatNextX <= 1 || queue.size <= 1) return queue to currentIndex
        val sourceIdx = minOf(currentIndex + repeatNextX - 1, queue.lastIndex)
        if (sourceIdx <= currentIndex) return queue to currentIndex
        val mutable = queue.toMutableList()
        val moved = mutable.removeAt(sourceIdx)
        mutable.add(currentIndex, moved)
        return mutable to currentIndex
    }

    fun <T> previousWithRepeatAll(
        queue: List<T>,
        currentIndex: Int
    ): Pair<List<T>, Int> {
        if (queue.isEmpty() || currentIndex !in queue.indices) return queue to currentIndex
        if (currentIndex > 0) return queue to (currentIndex - 1)
        if (queue.size <= 1) return queue to currentIndex
        val mutable = queue.toMutableList()
        val last = mutable.removeAt(mutable.lastIndex)
        mutable.add(0, last)
        return mutable to 0
    }

    fun <T> shuffleUpcoming(
        queue: List<T>,
        currentIndex: Int,
        random: Random = Random.Default
    ): List<T> {
        if (currentIndex + 1 >= queue.lastIndex) return queue
        val prefix = queue.subList(0, currentIndex + 1)
        val upcoming = queue.subList(currentIndex + 1, queue.size)
        var shuffled = upcoming.shuffled(random)
        if (shuffled == upcoming && upcoming.size >= 2) {
            shuffled = upcoming.drop(1) + upcoming.first()
        }
        return prefix + shuffled
    }

    fun moveSelectedItems(
        queue: List<QueueItem>,
        selectedUids: Set<Long>,
        delta: Int
    ): List<QueueItem> {
        if (selectedUids.isEmpty() || delta == 0 || queue.size < 2) return queue
        val mutable = queue.toMutableList()
        if (delta < 0) {
            for (i in 1 until mutable.size) {
                if (mutable[i].uid in selectedUids && mutable[i - 1].uid !in selectedUids) {
                    val tmp = mutable[i - 1]
                    mutable[i - 1] = mutable[i]
                    mutable[i] = tmp
                }
            }
        } else {
            for (i in mutable.lastIndex - 1 downTo 0) {
                if (mutable[i].uid in selectedUids && mutable[i + 1].uid !in selectedUids) {
                    val tmp = mutable[i + 1]
                    mutable[i + 1] = mutable[i]
                    mutable[i] = tmp
                }
            }
        }
        return mutable
    }

    fun moveSelectedAfterCurrent(
        queue: List<QueueItem>,
        currentIndex: Int,
        selectedUids: Set<Long>
    ): List<QueueItem> {
        if (selectedUids.isEmpty() || currentIndex !in queue.indices) return queue
        val currentUid = queue[currentIndex].uid
        val toMove = queue.filter { it.uid in selectedUids && it.uid != currentUid }
        if (toMove.isEmpty()) return queue
        val remaining = queue.filterNot { it.uid in selectedUids && it.uid != currentUid }.toMutableList()
        val newCurIdx = remaining.indexOfFirst { it.uid == currentUid }
        if (newCurIdx < 0) return queue
        remaining.addAll(newCurIdx + 1, toMove)
        return remaining
    }

    /**
     * Moves either a single dragged queue item or a multi-select group to [targetIndex].
     * When multiple items are selected and [draggedUid] is part of the selection, [draggedUid]
     * is placed first at the target position and all remaining selected items follow immediately
     * after it in their original relative order.
     */
    fun moveGroupToPosition(
        queue: List<QueueItem>,
        draggedUid: Long,
        selectedUids: Set<Long>,
        targetIndex: Int
    ): List<QueueItem> {
        if (queue.size < 2) return queue
        val draggedItem = queue.firstOrNull { it.uid == draggedUid } ?: return queue
        val movingBlock = if (draggedUid in selectedUids && selectedUids.size > 1) {
            listOf(draggedItem) + queue.filter { it.uid in selectedUids && it.uid != draggedUid }
        } else {
            listOf(draggedItem)
        }
        val movingUids = movingBlock.mapTo(HashSet(movingBlock.size)) { it.uid }
        val remaining = queue.filterNot { it.uid in movingUids }.toMutableList()
        val insertPos = targetIndex.coerceIn(0, remaining.size)
        remaining.addAll(insertPos, movingBlock)
        return remaining
    }
}
