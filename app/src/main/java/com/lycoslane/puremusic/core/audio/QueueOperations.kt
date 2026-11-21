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
        val mutable = queue.toMutableList()
        val finished = mutable.removeAt(currentIndex)
        val insertPos = (currentIndex + repeatNextX - 1).coerceIn(0, mutable.size)
        mutable.add(insertPos, finished)
        val nextIndex = currentIndex.coerceAtMost(mutable.lastIndex)
        return mutable to nextIndex
    }

    fun <T> advanceWithRepeatAll(
        queue: List<T>,
        currentIndex: Int
    ): Pair<List<T>, Int> {
        if (queue.isEmpty() || currentIndex !in queue.indices) return queue to currentIndex
        val mutable = queue.toMutableList()
        val finished = mutable.removeAt(currentIndex)
        mutable.add(finished)
        val nextIndex = currentIndex.coerceAtMost(mutable.lastIndex)
        return mutable to nextIndex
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
}
