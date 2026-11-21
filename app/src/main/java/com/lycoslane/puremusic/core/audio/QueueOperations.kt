package com.lycoslane.puremusic.core.audio

import com.lycoslane.puremusic.core.database.TrackEntity
import kotlin.random.Random

/**
 * Pure queue manipulation helpers for:
 * - Dynamic Shuffle within the next X upcoming tracks
 * - Repeat X (re-inserting the finished track X positions ahead in the queue)
 * - Shuffling upcoming tracks in the working queue
 */
object QueueOperations {

    fun moveRandomFromWindowToNext(
        queue: List<TrackEntity>,
        currentIndex: Int,
        windowSize: Int,
        random: Random = Random.Default
    ): List<TrackEntity> {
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

    fun advanceWithRepeatX(
        queue: List<TrackEntity>,
        currentIndex: Int,
        repeatNextX: Int
    ): Pair<List<TrackEntity>, Int> {
        if (queue.isEmpty() || currentIndex !in queue.indices) return queue to currentIndex
        if (repeatNextX <= 0) return queue to (currentIndex + 1)
        val mutable = queue.toMutableList()
        val finished = mutable.removeAt(currentIndex)
        val insertPos = (currentIndex + repeatNextX - 1).coerceIn(0, mutable.size)
        mutable.add(insertPos, finished)
        val nextIndex = currentIndex.coerceAtMost(mutable.lastIndex)
        return mutable to nextIndex
    }

    fun shuffleUpcoming(
        queue: List<TrackEntity>,
        currentIndex: Int,
        random: Random = Random.Default
    ): List<TrackEntity> {
        if (currentIndex + 1 >= queue.lastIndex) return queue
        val prefix = queue.subList(0, currentIndex + 1)
        val upcoming = queue.subList(currentIndex + 1, queue.size).shuffled(random)
        return prefix + upcoming
    }
}
