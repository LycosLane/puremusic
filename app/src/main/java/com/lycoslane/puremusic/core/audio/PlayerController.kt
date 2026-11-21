package com.lycoslane.puremusic.core.audio

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lycoslane.puremusic.core.database.PlayHistoryEntity
import com.lycoslane.puremusic.core.database.PureMusicDao
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.core.preferences.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.pow

enum class LoopMode { OFF, ALL, TRACK }
enum class ShuffleMode { OFF, DYNAMIC, QUEUE }

data class PlayerState(
    val currentTrack: TrackEntity? = null,
    val queue: List<TrackEntity> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
    val pitchSemitones: Int = 0,
    val skipIntroOutroSilence: Boolean = false,
    val loopMode: LoopMode = LoopMode.OFF,
    val shuffleMode: ShuffleMode = ShuffleMode.OFF,
    val shuffleWindowSize: Int = 10,
    val repeatNextX: Int = 0,
    val moodMix: MoodMixConfig = MoodMixConfig(),
    val eqEnabled: Boolean = false,
    val eqPreset: String = "flat",
    val eqBandsMb: List<Int> = listOf(0, 0, 0, 0, 0)
)

class PlayerController(
    context: Context,
    private val dao: PureMusicDao,
    private val preferences: AppPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val eqManager = EqualizerManager()
    private val exoPlayer: ExoPlayer = ExoPlayer.Builder(context).build()

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var allLibraryTracks: List<TrackEntity> = emptyList()
    private var progressJob: Job? = null
    private var loggedCurrentTrackPlay = false

    init {
        val prefs = preferences.settings.value
        _state.update {
            it.copy(
                speed = prefs.defaultSpeed,
                pitchSemitones = prefs.defaultPitchSemitones,
                skipIntroOutroSilence = prefs.skipIntroOutroSilence,
                moodMix = prefs.moodMix,
                eqEnabled = prefs.eqEnabled,
                eqPreset = prefs.eqPreset,
                eqBandsMb = prefs.eqBandsMb
            )
        }

        exoPlayer.addListener(object : Player.Listener {
            @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) {
                    eqManager.attachToSession(
                        exoPlayer.audioSessionId,
                        _state.value.eqEnabled,
                        _state.value.eqBandsMb
                    )
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    onTrackFinished()
                }
            }
        })

        progressJob = scope.launch {
            while (isActive) {
                if (exoPlayer.isPlaying) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.coerceAtLeast(0L)
                    _state.update { it.copy(positionMs = pos, durationMs = dur) }
                    checkAndRecordPlayHistory(pos, dur)
                }
                delay(400L)
            }
        }
    }

    fun updateLibraryPool(tracks: List<TrackEntity>) {
        allLibraryTracks = tracks
    }

    fun playQueue(
        tracks: List<TrackEntity>,
        startIndex: Int = 0,
        shuffleQueue: Boolean = false,
        loopMode: LoopMode? = null
    ) {
        if (tracks.isEmpty()) return
        val working = if (shuffleQueue) tracks.shuffled() else tracks
        val idx = startIndex.coerceIn(0, working.lastIndex)
        _state.update {
            it.copy(
                queue = working,
                currentIndex = idx,
                shuffleMode = if (shuffleQueue) ShuffleMode.QUEUE else it.shuffleMode,
                loopMode = loopMode ?: it.loopMode
            )
        }
        startTrackAt(idx)
    }

    fun appendToQueue(tracks: List<TrackEntity>) {
        if (tracks.isEmpty()) return
        val wasEmpty = _state.value.queue.isEmpty()
        _state.update { it.copy(queue = it.queue + tracks) }
        if (wasEmpty) startTrackAt(0)
    }

    private fun startTrackAt(index: Int) {
        val q = _state.value.queue
        val track = q.getOrNull(index) ?: return
        loggedCurrentTrackPlay = false
        val uri = Uri.parse(track.contentUri ?: track.filePath)

        val builder = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .build()
            )

        if (track.trimStartMs > 0L || track.trimEndMs > 0L) {
            val endMs = if (track.trimEndMs > 0L && track.durationMs > track.trimEndMs) {
                track.durationMs - track.trimEndMs
            } else {
                androidx.media3.common.C.TIME_END_OF_SOURCE
            }
            builder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(track.trimStartMs)
                    .setEndPositionMs(endMs)
                    .build()
            )
        }

        _state.update { it.copy(currentTrack = track, currentIndex = index, positionMs = 0L, durationMs = track.durationMs) }
        exoPlayer.setMediaItem(builder.build())
        applyPlaybackParameters()
        exoPlayer.prepare()
        exoPlayer.play()
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
    }

    fun seekBy(deltaMs: Long) {
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, exoPlayer.duration.coerceAtLeast(0L))
        exoPlayer.seekTo(target)
        _state.update { it.copy(positionMs = target) }
    }

    fun seekTo(positionMs: Long) {
        exoPlayer.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun nextTrack(userSkipped: Boolean = true) {
        val s = _state.value
        val current = s.currentTrack
        if (userSkipped && !loggedCurrentTrackPlay && current != null) {
            scope.launch(Dispatchers.IO) {
                dao.updateTrack(current.copy(skipCount = current.skipCount + 1))
            }
        }
        val q = s.queue
        if (q.isEmpty()) return

        if (s.loopMode == LoopMode.TRACK && !userSkipped) {
            startTrackAt(s.currentIndex)
            return
        }

        // Dynamic Shuffle: pick random track from next X upcoming songs and move it into the next slot
        var workingQueue = q
        if (s.shuffleMode == ShuffleMode.DYNAMIC && workingQueue.size > s.currentIndex + 1) {
            workingQueue = QueueOperations.moveRandomFromWindowToNext(
                queue = workingQueue,
                currentIndex = s.currentIndex,
                windowSize = s.shuffleWindowSize
            )
            _state.update { it.copy(queue = workingQueue) }
        }

        // Repeat X: re-insert finished track at position X ahead instead of leaving it behind
        if (s.repeatNextX > 0 && workingQueue.size > 1) {
            val (reordered, nextIdx) = QueueOperations.advanceWithRepeatX(
                queue = workingQueue,
                currentIndex = s.currentIndex,
                repeatNextX = s.repeatNextX
            )
            _state.update { it.copy(queue = reordered) }
            startTrackAt(nextIdx)
            return
        }

        val nextIdx = s.currentIndex + 1
        if (nextIdx < workingQueue.size) {
            startTrackAt(nextIdx)
        } else if (s.moodMix.enabled && current != null && allLibraryTracks.isNotEmpty()) {
            val autoPicks = MoodMixEngine.pickNextTracks(current, allLibraryTracks, s.moodMix, limit = 5)
            if (autoPicks.isNotEmpty()) {
                val extended = workingQueue + autoPicks
                _state.update { it.copy(queue = extended) }
                startTrackAt(nextIdx)
            }
        } else if (s.loopMode == LoopMode.ALL) {
            startTrackAt(0)
        }
    }

    fun previousTrack() {
        val s = _state.value
        if (exoPlayer.currentPosition > 4000L) {
            seekTo(0L)
            return
        }
        val prevIdx = (s.currentIndex - 1).coerceAtLeast(0)
        startTrackAt(prevIdx)
    }

    private fun onTrackFinished() {
        nextTrack(userSkipped = false)
    }

    fun cycleLoopMode() {
        _state.update {
            val next = when (it.loopMode) {
                LoopMode.OFF -> LoopMode.ALL
                LoopMode.ALL -> LoopMode.TRACK
                LoopMode.TRACK -> LoopMode.OFF
            }
            it.copy(loopMode = next)
        }
    }

    fun cycleShuffleMode() {
        _state.update {
            val next = if (it.shuffleMode == ShuffleMode.DYNAMIC) ShuffleMode.OFF else ShuffleMode.DYNAMIC
            it.copy(shuffleMode = next)
        }
    }

    fun shuffleUpcomingQueue() {
        _state.update { s ->
            s.copy(queue = QueueOperations.shuffleUpcoming(s.queue, s.currentIndex))
        }
    }

    fun setRepeatNextX(x: Int) {
        _state.update { it.copy(repeatNextX = x.coerceAtLeast(0)) }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        _state.update { s ->
            if (fromIndex !in s.queue.indices || toIndex !in s.queue.indices) return@update s
            val mutable = s.queue.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            val newCurIdx = mutable.indexOfFirst { it.id == s.currentTrack?.id }.coerceAtLeast(0)
            s.copy(queue = mutable, currentIndex = newCurIdx)
        }
    }

    fun setSpeedAndPitch(speed: Float, pitchSemitones: Int) {
        val clampedSpeed = speed.coerceIn(0.5f, 3.0f)
        val clampedPitch = pitchSemitones.coerceIn(-12, 12)
        _state.update { it.copy(speed = clampedSpeed, pitchSemitones = clampedPitch) }
        applyPlaybackParameters()
    }

    private fun applyPlaybackParameters() {
        val s = _state.value
        val pitchFactor = 2.0.pow(s.pitchSemitones / 12.0).toFloat()
        exoPlayer.playbackParameters = PlaybackParameters(s.speed, pitchFactor)
    }

    fun updateEqualizer(enabled: Boolean, preset: String, bandsMb: List<Int>) {
        _state.update { it.copy(eqEnabled = enabled, eqPreset = preset, eqBandsMb = bandsMb) }
        eqManager.applySettings(enabled, bandsMb)
        preferences.update { it.copy(eqEnabled = enabled, eqPreset = preset, eqBandsMb = bandsMb) }
    }

    fun updateMoodMix(config: MoodMixConfig) {
        _state.update { it.copy(moodMix = config) }
        preferences.update { it.copy(moodMix = config) }
    }

    fun setSkipIntroOutroSilence(enabled: Boolean) {
        _state.update { it.copy(skipIntroOutroSilence = enabled) }
        preferences.update { it.copy(skipIntroOutroSilence = enabled) }
    }

    fun updateTrackTrimFade(trimStartMs: Long, trimEndMs: Long, fadeInMs: Long, fadeOutMs: Long) {
        val cur = _state.value.currentTrack ?: return
        val updated = cur.copy(
            trimStartMs = trimStartMs.coerceAtLeast(0L),
            trimEndMs = trimEndMs.coerceAtLeast(0L),
            fadeInMs = fadeInMs.coerceIn(0L, 10_000L),
            fadeOutMs = fadeOutMs.coerceIn(0L, 10_000L)
        )
        _state.update { it.copy(currentTrack = updated) }
        scope.launch(Dispatchers.IO) { dao.updateTrack(updated) }
    }

    private fun checkAndRecordPlayHistory(posMs: Long, durMs: Long) {
        if (loggedCurrentTrackPlay || durMs <= 0L) return
        val track = _state.value.currentTrack ?: return
        val prefs = preferences.settings.value
        val minMs = prefs.playThresholdMinSeconds * 1000L
        val pctMs = (durMs * prefs.playThresholdPercent) / 100L
        if (posMs >= minOf(minMs, pctMs)) {
            loggedCurrentTrackPlay = true
            val now = System.currentTimeMillis()
            scope.launch(Dispatchers.IO) {
                dao.insertPlayHistory(PlayHistoryEntity(trackId = track.id, playedAtMs = now, durationListenedMs = posMs))
                dao.updateTrack(track.copy(playCount = track.playCount + 1, lastPlayedAtMs = now))
            }
        }
    }

    fun release() {
        progressJob?.cancel()
        eqManager.release()
        exoPlayer.release()
    }
}
