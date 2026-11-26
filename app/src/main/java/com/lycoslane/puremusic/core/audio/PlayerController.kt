package com.lycoslane.puremusic.core.audio

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.lycoslane.puremusic.core.database.PlayHistoryEntity
import com.lycoslane.puremusic.core.database.PureMusicDao
import com.lycoslane.puremusic.core.database.TrackEntity
import com.lycoslane.puremusic.core.preferences.AppPreferences
import com.lycoslane.puremusic.core.preferences.SavedPlaybackState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

enum class LoopMode { OFF, ALL, TRACK }
enum class ShuffleMode { OFF, DYNAMIC, QUEUE }

data class PlayerState(
    val currentTrack: TrackEntity? = null,
    val queueItems: List<QueueItem> = emptyList(),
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
    val queueRepeatMode: QueueRepeatMode = QueueRepeatMode.OFF,
    val sessionHistory: List<TrackEntity> = emptyList(),
    val sessionStartedAtMs: Long = 0L,
    val sourcePlaylistId: Long? = null,
    val sourcePlaylistName: String? = null,
    val sourcePlaylistTrackCount: Int = 0,
    val moodMix: MoodMixConfig = MoodMixConfig(),
    val moodMixPreview: List<TrackEntity> = emptyList(),
    val isPlayingMoodMixTrack: Boolean = false,
    val partyModeEnabled: Boolean = false,
    val partyCrossfadeSeconds: Int = 10,
    val partyBpmMatchEnabled: Boolean = true,
    val outgoingTrack: TrackEntity? = null,
    val crossfadeProgress: Float = 0f,
    val eqEnabled: Boolean = false,
    val eqPreset: String = "flat",
    val eqBandsMb: List<Int> = listOf(0, 0, 0, 0, 0),
    val sleepTimerRemainingSec: Int = 0
) {
    val queue: List<TrackEntity> get() = queueItems.map { it.track }
    val repeatNextX: Int get() = queueRepeatMode.windowSize
    val isCrossfading: Boolean get() = outgoingTrack != null && crossfadeProgress in 0.001f..0.999f
}

class PlayerController(
    context: Context,
    private val dao: PureMusicDao,
    private val preferences: AppPreferences
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    companion object {
        private const val TAG = "PlayerController"
        private const val POSITION_PERSIST_INTERVAL_MS = 3_000L
    }

    private data class PendingTrackStart(
        val index: Int,
        val autoPlay: Boolean,
        val initialSeekMs: Long = 0L
    )

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var pendingTrackStart: PendingTrackStart? = null
    private var hasUserInteractedWithQueue = false
    private var lastPersistedPositionMs: Long = -1L
    private var lastPersistedAtElapsedMs: Long = 0L

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var allLibraryTracks: List<TrackEntity> = emptyList()
    private var progressJob: Job? = null
    private var crossfadeUiJob: Job? = null
    private var moodMixPreviewJob: Job? = null
    private var moodMixPrefsJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var loggedCurrentTrackPlay = false
    private var crossfadeTriggeredForUid: Long? = null
    private var crossfadeCooldownUntilMs: Long = 0L
    private var moodMixSession = MoodMixSessionState()

    private var activeCrossfadeOutgoingTrack: TrackEntity? = null
    private var activeCrossfadeOutgoingIndex: Int = 0
    private var activeCrossfadeOutgoingIsMoodMix: Boolean = false
    private var activeCrossfadeStartPosMs: Long = 0L

    fun currentMoodMixSession(): MoodMixSessionState = moodMixSession

    init {
        val prefs = preferences.settings.value
        val savedPlayback = preferences.loadPlaybackState()
        _state.update {
            it.copy(
                speed = prefs.defaultSpeed,
                pitchSemitones = prefs.defaultPitchSemitones,
                skipIntroOutroSilence = prefs.skipIntroOutroSilence,
                loopMode = savedPlayback.loopMode,
                shuffleMode = savedPlayback.shuffleMode,
                queueRepeatMode = savedPlayback.queueRepeatMode,
                moodMix = prefs.moodMix,
                partyModeEnabled = prefs.partyModeEnabled,
                partyCrossfadeSeconds = prefs.partyCrossfadeSeconds,
                partyBpmMatchEnabled = prefs.partyBpmMatchEnabled,
                eqEnabled = prefs.eqEnabled,
                eqPreset = prefs.eqPreset,
                eqBandsMb = prefs.eqBandsMb
            )
        }

        connectToService()
        restoreSavedPlaybackState(savedPlayback)
    }

    private fun restoreSavedPlaybackState(saved: SavedPlaybackState) {
        if (saved.queueTrackIds.isEmpty()) return
        scope.launch {
            val tracks = withContext(Dispatchers.IO) { dao.getAllTracksOnce() }
            if (hasUserInteractedWithQueue || _state.value.queueItems.isNotEmpty() || tracks.isEmpty()) {
                return@launch
            }
            val byId = tracks.associateBy { it.id }
            val restoredTracks = ArrayList<TrackEntity>(saved.queueTrackIds.size)
            var adjustedIndex = 0
            saved.queueTrackIds.forEachIndexed { oldIdx, id ->
                val track = byId[id]
                if (track != null) {
                    if (oldIdx < saved.currentIndex) adjustedIndex++
                    restoredTracks.add(track)
                }
            }
            if (restoredTracks.isEmpty()) return@launch

            val safeIndex = adjustedIndex.coerceIn(0, restoredTracks.lastIndex)
            val currentTrack = restoredTracks[safeIndex]
            val maxPos = if (currentTrack.durationMs > 0L) {
                (currentTrack.durationMs - 1_000L).coerceAtLeast(0L)
            } else {
                Long.MAX_VALUE
            }
            val safePositionMs = saved.positionMs.coerceIn(0L, maxPos)
            val wrapped = QueueOperations.wrapTracks(restoredTracks)

            _state.update { s ->
                s.copy(
                    queueItems = wrapped,
                    currentIndex = safeIndex,
                    currentTrack = currentTrack,
                    isPlaying = false,
                    positionMs = safePositionMs,
                    durationMs = currentTrack.durationMs,
                    loopMode = saved.loopMode,
                    shuffleMode = saved.shuffleMode,
                    queueRepeatMode = saved.queueRepeatMode,
                    sourcePlaylistId = saved.sourcePlaylistId,
                    sourcePlaylistName = saved.sourcePlaylistName,
                    sourcePlaylistTrackCount = if (saved.sourcePlaylistId != null) restoredTracks.size else 0
                )
            }
            lastPersistedPositionMs = safePositionMs
            lastPersistedAtElapsedMs = SystemClock.elapsedRealtime()

            val controller = mediaController
            if (controller != null && controller.isConnected) {
                if (!controller.isPlaying && controller.currentMediaItem == null) {
                    prepareMediaItemOnController(
                        controller = controller,
                        track = currentTrack,
                        autoPlay = false,
                        initialSeekMs = safePositionMs
                    )
                }
            } else {
                pendingTrackStart = PendingTrackStart(
                    index = safeIndex,
                    autoPlay = false,
                    initialSeekMs = safePositionMs
                )
            }
        }
    }

    fun persistCurrentState() {
        persistPlaybackState()
    }

    private fun persistPlaybackState(forcePositionMs: Long? = null) {
        val s = _state.value
        val pos = (forcePositionMs ?: mediaController?.currentPosition?.takeIf { it >= 0L } ?: s.positionMs)
            .coerceAtLeast(0L)
        lastPersistedPositionMs = pos
        lastPersistedAtElapsedMs = SystemClock.elapsedRealtime()
        preferences.savePlaybackState(
            SavedPlaybackState(
                queueTrackIds = s.queueItems.map { it.track.id },
                currentIndex = s.currentIndex.coerceAtLeast(0),
                positionMs = pos,
                loopMode = s.loopMode,
                shuffleMode = s.shuffleMode,
                queueRepeatMode = s.queueRepeatMode,
                sourcePlaylistId = s.sourcePlaylistId,
                sourcePlaylistName = s.sourcePlaylistName
            )
        )
    }

    private fun startProgressPolling() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive) {
                val player = mediaController
                if (player != null && player.isPlaying) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val rawDur = player.duration
                    val dur = if (rawDur > 0L) rawDur else _state.value.durationMs
                    _state.update { it.copy(positionMs = pos, durationMs = if (rawDur > 0L) rawDur else it.durationMs) }
                    checkAndRecordPlayHistory(pos, dur)
                    checkAndTriggerPartyCrossfade(pos, rawDur)
                    val nowElapsed = SystemClock.elapsedRealtime()
                    if (nowElapsed - lastPersistedAtElapsedMs >= POSITION_PERSIST_INTERVAL_MS &&
                        abs(pos - lastPersistedPositionMs) >= 1_000L
                    ) {
                        persistPlaybackState(forcePositionMs = pos)
                    }
                }
                delay(400L)
            }
        }
    }

    private fun checkAndTriggerPartyCrossfade(posMs: Long, playerDurationMs: Long) {
        val s = _state.value
        if (!s.partyModeEnabled) return
        if (SystemClock.elapsedRealtime() < crossfadeCooldownUntilMs) return
        val track = s.currentTrack ?: return
        val activeKey = if (s.isPlayingMoodMixTrack) {
            -track.id
        } else {
            s.queueItems.getOrNull(s.currentIndex)?.uid ?: -track.id
        }
        if (crossfadeTriggeredForUid == activeKey) return

        val effectiveEndMs = if (playerDurationMs > 0L) {
            playerDurationMs
        } else if (track.durationMs > track.trimStartMs + track.trimEndMs) {
            track.durationMs - track.trimStartMs - track.trimEndMs
        } else {
            track.durationMs
        }
        val crossfadeMs = s.partyCrossfadeSeconds.coerceIn(2, 15) * 1000L
        val remainingMs = effectiveEndMs - posMs
        if (effectiveEndMs > crossfadeMs + 4_000L && remainingMs in 500L..crossfadeMs) {
            crossfadeTriggeredForUid = activeKey
            nextTrack(userSkipped = false, useCrossfade = true)
        }
    }

    private fun stopProgressPolling() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun ensureConnectedController(): MediaController? {
        val current = mediaController
        if (current != null && current.isConnected) return current
        if (current != null && !current.isConnected) {
            mediaController = null
            controllerFuture = null
        }
        if (controllerFuture == null) {
            connectToService()
        }
        return null
    }

    private fun connectToService() {
        val sessionToken = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, sessionToken)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    if (mediaController === controller) {
                        mediaController = null
                    }
                    controllerFuture = null
                    stopProgressPolling()
                    clearCrossfadeUiState(cancelServiceCrossfade = false)
                    _state.update { it.copy(isPlaying = false) }
                    persistPlaybackState()
                }
            })
            .buildAsync()
        controllerFuture = future
        future.addListener({
            val controller = runCatching { future.get() }
                .onFailure { Log.w(TAG, "Failed to connect MediaController", it) }
                .getOrNull() ?: run {
                controllerFuture = null
                return@addListener
            }
            mediaController = controller
            controller.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.update { it.copy(isPlaying = isPlaying) }
                    if (isPlaying) {
                        startProgressPolling()
                    } else {
                        stopProgressPolling()
                        clearCrossfadeUiState(cancelServiceCrossfade = false)
                        persistPlaybackState(forcePositionMs = controller.currentPosition.coerceAtLeast(0L))
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        onTrackFinished()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    Log.w(TAG, "MediaController player error: ${error.errorCodeName}", error)
                    stopProgressPolling()
                    clearCrossfadeUiState(cancelServiceCrossfade = false)
                    _state.update { it.copy(isPlaying = false) }
                }
            })

            val s = _state.value
            sendEqCommand(s.eqEnabled, s.eqBandsMb)
            sendSilenceSkipCommand(s.skipIntroOutroSilence)
            sendAudioGuardCommand(s.currentTrack)
            applyPlaybackParameters()
            if (controller.isPlaying) {
                startProgressPolling()
            }

            val pending = pendingTrackStart
            if (pending != null) {
                pendingTrackStart = null
                if (pending.autoPlay) {
                    startTrackAt(pending.index, autoPlay = true, initialSeekMs = pending.initialSeekMs)
                } else if (!controller.isPlaying && controller.currentMediaItem == null) {
                    val track = _state.value.queueItems.getOrNull(pending.index)?.track
                    if (track != null) {
                        prepareMediaItemOnController(
                            controller = controller,
                            track = track,
                            autoPlay = false,
                            initialSeekMs = pending.initialSeekMs
                        )
                    }
                }
            }
        }, ContextCompat.getMainExecutor(appContext))
    }

    fun refreshMoodMixPreview(debounceMs: Long = 0L) {
        moodMixPreviewJob?.cancel()
        val s = _state.value
        val current = s.currentTrack
        val config = s.moodMix
        val history = s.sessionHistory
        val pool = allLibraryTracks
        val session = moodMixSession
        if (!config.enabled || current == null || pool.isEmpty()) {
            _state.update { it.copy(moodMixPreview = emptyList()) }
            return
        }
        moodMixPreviewJob = scope.launch(Dispatchers.Default) {
            if (debounceMs > 0L) delay(debounceMs)
            val excludeIds = history.takeLast(10).map { it.id }.toSet()
            val preview = MoodMixEngine.pickNextTracks(
                currentTrack = current,
                candidates = pool,
                config = config,
                limit = 7,
                excludeIds = excludeIds,
                session = session
            )
            _state.update { latest ->
                if (latest.moodMix == config && latest.currentTrack?.id == current.id) {
                    latest.copy(moodMixPreview = preview)
                } else {
                    latest
                }
            }
        }
    }

    private fun computeMoodMixPreview(
        current: TrackEntity?,
        config: MoodMixConfig,
        history: List<TrackEntity>
    ): List<TrackEntity> {
        if (!config.enabled || current == null || allLibraryTracks.isEmpty()) return emptyList()
        val excludeIds = history.takeLast(10).map { it.id }.toSet()
        return MoodMixEngine.pickNextTracks(
            currentTrack = current,
            candidates = allLibraryTracks,
            config = config,
            limit = 7,
            excludeIds = excludeIds,
            session = moodMixSession
        )
    }

    fun updateLibraryPool(tracks: List<TrackEntity>) {
        allLibraryTracks = tracks
        val byId = tracks.associateBy { it.id }
        _state.update { s ->
            val updatedQueue = s.queueItems.mapNotNull { item ->
                byId[item.track.id]?.let { fresh -> item.copy(track = fresh) }
            }
            val updatedIdx = when {
                updatedQueue.isEmpty() -> -1
                s.currentIndex in updatedQueue.indices -> s.currentIndex
                else -> updatedQueue.lastIndex
            }
            val updatedCurrent = s.currentTrack?.let { byId[it.id] }
            val updatedHistory = s.sessionHistory.mapNotNull { byId[it.id] }
            s.copy(
                queueItems = updatedQueue,
                currentIndex = updatedIdx,
                currentTrack = updatedCurrent,
                sessionHistory = updatedHistory
            )
        }
        if (_state.value.moodMix.enabled) {
            refreshMoodMixPreview()
        }
    }

    fun playQueue(
        tracks: List<TrackEntity>,
        startIndex: Int = 0,
        shuffleQueue: Boolean = false,
        loopMode: LoopMode? = null,
        sourcePlaylistId: Long? = null,
        sourcePlaylistName: String? = null
    ) {
        if (tracks.isEmpty()) return
        hasUserInteractedWithQueue = true
        val working = if (shuffleQueue) tracks.shuffled() else tracks
        val wrapped = QueueOperations.wrapTracks(working)
        val idx = startIndex.coerceIn(0, wrapped.lastIndex)
        val now = System.currentTimeMillis()
        moodMixSession = MoodMixSessionState()
        _state.update {
            it.copy(
                queueItems = wrapped,
                currentIndex = idx,
                shuffleMode = if (shuffleQueue) ShuffleMode.QUEUE else ShuffleMode.OFF,
                loopMode = loopMode ?: LoopMode.OFF,
                queueRepeatMode = QueueRepeatMode.OFF,
                isPlayingMoodMixTrack = false,
                sessionHistory = emptyList(),
                sessionStartedAtMs = now,
                sourcePlaylistId = sourcePlaylistId,
                sourcePlaylistName = sourcePlaylistName,
                sourcePlaylistTrackCount = if (sourcePlaylistId != null) tracks.size else 0
            )
        }
        startTrackAt(idx)
    }

    fun playQueueItemAt(index: Int) {
        if (index !in _state.value.queueItems.indices) return
        hasUserInteractedWithQueue = true
        startTrackAt(index)
    }

    fun playMoodMixTrack(track: TrackEntity) {
        hasUserInteractedWithQueue = true
        val currentIdx = _state.value.currentIndex
        startTrackInternal(track = track, index = currentIdx, isMoodMixTrack = true, autoPlay = true)
    }

    fun appendToQueue(tracks: List<TrackEntity>, loopMode: LoopMode? = null) {
        if (tracks.isEmpty()) return
        hasUserInteractedWithQueue = true
        val wasEmpty = _state.value.queueItems.isEmpty()
        val wrapped = QueueOperations.wrapTracks(tracks)
        _state.update {
            it.copy(
                queueItems = it.queueItems + wrapped,
                loopMode = loopMode ?: it.loopMode
            )
        }
        if (wasEmpty) {
            _state.update { it.copy(sessionHistory = emptyList(), sessionStartedAtMs = System.currentTimeMillis()) }
            startTrackAt(0)
        } else {
            persistPlaybackState()
        }
    }

    private fun startTrackAt(index: Int, autoPlay: Boolean = true, initialSeekMs: Long = 0L) {
        val q = _state.value.queueItems
        val track = q.getOrNull(index)?.track ?: return
        startTrackInternal(
            track = track,
            index = index,
            isMoodMixTrack = false,
            autoPlay = autoPlay,
            initialSeekMs = initialSeekMs
        )
    }

    private fun clearCrossfadeUiState(cancelServiceCrossfade: Boolean = false) {
        crossfadeUiJob?.cancel()
        crossfadeUiJob = null
        activeCrossfadeOutgoingTrack = null
        _state.update { it.copy(outgoingTrack = null, crossfadeProgress = 0f) }
        if (cancelServiceCrossfade) {
            mediaController?.sendCustomCommand(PlaybackService.CMD_CANCEL_CROSSFADE, Bundle.EMPTY)
        }
    }

    private fun prepareMediaItemOnController(
        controller: MediaController,
        track: TrackEntity,
        autoPlay: Boolean,
        initialSeekMs: Long
    ) {
        val safeSeekMs = initialSeekMs.coerceAtLeast(0L)
        val uri = Uri.parse(track.contentUri ?: track.filePath)
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
        track.coverPath?.let { path ->
            val file = File(path)
            if (file.exists()) {
                metadataBuilder.setArtworkUri(Uri.fromFile(file))
            }
        }

        val builder = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(metadataBuilder.build())

        if (track.trimStartMs > 0L || track.trimEndMs > 0L) {
            val endMs = if (track.trimEndMs > 0L && track.durationMs > track.trimEndMs) {
                track.durationMs - track.trimEndMs
            } else {
                C.TIME_END_OF_SOURCE
            }
            if (endMs == C.TIME_END_OF_SOURCE || endMs > track.trimStartMs) {
                builder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(track.trimStartMs)
                        .setEndPositionMs(endMs)
                        .build()
                )
            }
        }

        sendFadeCommand(track, safeSeekMs)
        sendAudioGuardCommand(track)
        if (safeSeekMs > 0L) {
            controller.setMediaItem(builder.build(), safeSeekMs)
        } else {
            controller.setMediaItem(builder.build())
        }
        applyPlaybackParameters()
        controller.prepare()
        if (autoPlay) {
            controller.play()
        } else {
            controller.pause()
        }
    }

    private fun startTrackInternal(
        track: TrackEntity,
        index: Int,
        isMoodMixTrack: Boolean,
        autoPlay: Boolean = true,
        initialSeekMs: Long = 0L
    ) {
        loggedCurrentTrackPlay = false
        crossfadeTriggeredForUid = null
        crossfadeCooldownUntilMs = SystemClock.elapsedRealtime() + 2_000L
        clearCrossfadeUiState()

        if (isMoodMixTrack) {
            moodMixSession = moodMixSession.copy(
                stepCount = moodMixSession.stepCount + 1,
                anchorIntensity = if (moodMixSession.anchorIntensity >= 0f) {
                    moodMixSession.anchorIntensity
                } else {
                    MoodMixEngine.computeTrackIntensity(track)
                }
            )
        }

        val safeSeekMs = initialSeekMs.coerceAtLeast(0L)
        _state.update { s ->
            val updatedHistory = if (s.sessionHistory.lastOrNull()?.id == track.id) {
                s.sessionHistory
            } else {
                s.sessionHistory + track
            }
            s.copy(
                currentTrack = track,
                currentIndex = index,
                isPlayingMoodMixTrack = isMoodMixTrack,
                moodMixPreview = if (s.moodMix.enabled) s.moodMixPreview else emptyList(),
                positionMs = safeSeekMs,
                durationMs = track.durationMs,
                sessionHistory = updatedHistory,
                sessionStartedAtMs = if (s.sessionStartedAtMs == 0L) System.currentTimeMillis() else s.sessionStartedAtMs
            )
        }
        persistPlaybackState(forcePositionMs = safeSeekMs)
        if (_state.value.moodMix.enabled) {
            refreshMoodMixPreview()
        }

        val controller = ensureConnectedController()
        if (controller == null) {
            pendingTrackStart = PendingTrackStart(
                index = index,
                autoPlay = autoPlay,
                initialSeekMs = safeSeekMs
            )
            return
        }

        prepareMediaItemOnController(
            controller = controller,
            track = track,
            autoPlay = autoPlay,
            initialSeekMs = safeSeekMs
        )
    }

    fun togglePlayPause() {
        val controller = ensureConnectedController() ?: run {
            val cur = _state.value
            if (cur.currentTrack != null && cur.currentIndex >= 0) {
                pendingTrackStart = PendingTrackStart(
                    index = cur.currentIndex,
                    autoPlay = true,
                    initialSeekMs = cur.positionMs
                )
            }
            return
        }
        if (controller.isPlaying) {
            controller.pause()
            persistPlaybackState(forcePositionMs = controller.currentPosition.coerceAtLeast(0L))
        } else {
            if (controller.currentMediaItem == null) {
                val cur = _state.value
                val track = cur.currentTrack ?: cur.queueItems.getOrNull(cur.currentIndex)?.track
                if (track != null) {
                    startTrackInternal(
                        track = track,
                        index = cur.currentIndex,
                        isMoodMixTrack = cur.isPlayingMoodMixTrack,
                        autoPlay = true,
                        initialSeekMs = cur.positionMs
                    )
                    return
                }
            }
            controller.play()
        }
    }

    fun seekBy(deltaMs: Long) {
        val controller = mediaController ?: return
        val prevTrack = activeCrossfadeOutgoingTrack
        if (deltaMs < 0L && prevTrack != null && _state.value.outgoingTrack != null) {
            val rewindTargetMs = (activeCrossfadeStartPosMs - 4_000L).coerceAtLeast(0L)
            startTrackInternal(
                track = prevTrack,
                index = activeCrossfadeOutgoingIndex,
                isMoodMixTrack = activeCrossfadeOutgoingIsMoodMix,
                autoPlay = _state.value.isPlaying,
                initialSeekMs = rewindTargetMs
            )
            return
        }
        clearCrossfadeUiState(cancelServiceCrossfade = true)
        val target = (controller.currentPosition + deltaMs).coerceIn(0L, controller.duration.coerceAtLeast(0L))
        controller.seekTo(target)
        _state.update { it.copy(positionMs = target) }
        _state.value.currentTrack?.let { sendFadeCommand(it, target) }
        persistPlaybackState(forcePositionMs = target)
    }

    fun seekTo(positionMs: Long) {
        val controller = mediaController ?: return
        clearCrossfadeUiState(cancelServiceCrossfade = true)
        val clamped = positionMs.coerceAtLeast(0L)
        controller.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
        _state.value.currentTrack?.let { sendFadeCommand(it, clamped) }
        persistPlaybackState(forcePositionMs = clamped)
    }

    private fun crossfadeToTrackAt(index: Int, outgoingTrack: TrackEntity?) {
        val q = _state.value.queueItems
        val track = q.getOrNull(index)?.track ?: return
        crossfadeTrackInternal(
            track = track,
            index = index,
            isMoodMixTrack = false,
            outgoingTrack = outgoingTrack
        )
    }

    private fun crossfadeTrackInternal(
        track: TrackEntity,
        index: Int,
        isMoodMixTrack: Boolean,
        outgoingTrack: TrackEntity?
    ) {
        val controller = mediaController
        if (controller == null) {
            startTrackInternal(track = track, index = index, isMoodMixTrack = isMoodMixTrack)
            return
        }

        loggedCurrentTrackPlay = false
        crossfadeTriggeredForUid = null
        crossfadeCooldownUntilMs = SystemClock.elapsedRealtime() + 2_000L

        val s = _state.value
        val prevIndex = s.currentIndex
        val prevIsMoodMix = s.isPlayingMoodMixTrack
        val prevPosMs = controller.currentPosition.coerceAtLeast(0L)
        val crossfadeMs = s.partyCrossfadeSeconds.coerceIn(2, 15) * 1000L

        if (isMoodMixTrack) {
            moodMixSession = moodMixSession.copy(
                stepCount = moodMixSession.stepCount + 1,
                anchorIntensity = if (moodMixSession.anchorIntensity >= 0f) {
                    moodMixSession.anchorIntensity
                } else {
                    MoodMixEngine.computeTrackIntensity(track)
                }
            )
        }

        val initialSpeed = if (s.partyBpmMatchEnabled) {
            PartyMixCalculator.computeInitialBpmMatchSpeed(
                outgoingBpm = outgoingTrack?.bpm ?: 0,
                incomingBpm = track.bpm,
                baseSpeed = s.speed
            )
        } else {
            s.speed
        }
        val pitchFactor = 2.0.pow(s.pitchSemitones / 12.0).toFloat()

        activeCrossfadeOutgoingTrack = outgoingTrack
        activeCrossfadeOutgoingIndex = prevIndex
        activeCrossfadeOutgoingIsMoodMix = prevIsMoodMix
        activeCrossfadeStartPosMs = prevPosMs

        _state.update { cur ->
            val updatedHistory = if (cur.sessionHistory.lastOrNull()?.id == track.id) {
                cur.sessionHistory
            } else {
                cur.sessionHistory + track
            }
            cur.copy(
                currentTrack = track,
                currentIndex = index,
                isPlayingMoodMixTrack = isMoodMixTrack,
                moodMixPreview = if (cur.moodMix.enabled) cur.moodMixPreview else emptyList(),
                outgoingTrack = outgoingTrack,
                crossfadeProgress = if (outgoingTrack != null) 0.01f else 0f,
                positionMs = 0L,
                durationMs = track.durationMs,
                sessionHistory = updatedHistory,
                sessionStartedAtMs = if (cur.sessionStartedAtMs == 0L) System.currentTimeMillis() else cur.sessionStartedAtMs
            )
        }
        persistPlaybackState(forcePositionMs = 0L)
        if (_state.value.moodMix.enabled) {
            refreshMoodMixPreview()
        }

        val args = Bundle().apply {
            putString(PlaybackService.EXTRA_MEDIA_URI, track.contentUri ?: track.filePath)
            putString(PlaybackService.EXTRA_TITLE, track.title)
            putString(PlaybackService.EXTRA_ARTIST, track.artist)
            putString(PlaybackService.EXTRA_ALBUM, track.album)
            putString(PlaybackService.EXTRA_COVER_PATH, track.coverPath)
            putLong(PlaybackService.EXTRA_TRIM_START_MS, track.trimStartMs)
            putLong(PlaybackService.EXTRA_TRIM_END_MS, track.trimEndMs)
            putLong(PlaybackService.EXTRA_TRACK_DURATION_MS, track.durationMs)
            putLong(PlaybackService.EXTRA_FADE_IN_MS, track.fadeInMs)
            putLong(PlaybackService.EXTRA_FADE_OUT_MS, track.fadeOutMs)
            putLong(PlaybackService.EXTRA_CROSSFADE_MS, crossfadeMs)
            putFloat(PlaybackService.EXTRA_INITIAL_SPEED, initialSpeed)
            putFloat(PlaybackService.EXTRA_TARGET_SPEED, s.speed)
            putFloat(PlaybackService.EXTRA_PITCH_FACTOR, pitchFactor)
        }
        controller.sendCustomCommand(PlaybackService.CMD_CROSSFADE_NEXT, args)
        sendAudioGuardCommand(track)

        crossfadeUiJob?.cancel()
        if (outgoingTrack != null) {
            crossfadeUiJob = scope.launch {
                val startElapsed = SystemClock.elapsedRealtime()
                while (isActive) {
                    val p = ((SystemClock.elapsedRealtime() - startElapsed).toFloat() / crossfadeMs.toFloat())
                        .coerceIn(0.01f, 1f)
                    _state.update { it.copy(crossfadeProgress = p) }
                    if (p >= 1f) break
                    delay(32L)
                }
                activeCrossfadeOutgoingTrack = null
                _state.update { it.copy(outgoingTrack = null, crossfadeProgress = 0f) }
            }
        }
    }

    fun nextTrack(userSkipped: Boolean = true, useCrossfade: Boolean = false) {
        val s = _state.value
        val current = s.currentTrack
        if (userSkipped && current != null) {
            if (!loggedCurrentTrackPlay) {
                scope.launch(Dispatchers.IO) {
                    dao.incrementSkipCount(current.id)
                }
            }
            if (s.isPlayingMoodMixTrack || s.moodMix.enabled) {
                val artistTokens = MoodMixEngine.splitArtistTokens(current.artist)
                val genreNorm = current.genre.trim().lowercase()
                moodMixSession = moodMixSession.copy(
                    dislikedArtists = moodMixSession.dislikedArtists + artistTokens,
                    dislikedGenres = if (genreNorm.isNotEmpty()) {
                        moodMixSession.dislikedGenres + genreNorm
                    } else {
                        moodMixSession.dislikedGenres
                    }
                )
            }
        }
        val q = s.queueItems

        fun launchTrack(idx: Int) {
            if (useCrossfade) {
                crossfadeToTrackAt(idx, outgoingTrack = current)
            } else {
                startTrackAt(idx)
            }
        }

        if (s.loopMode == LoopMode.TRACK && !userSkipped && current != null) {
            if (useCrossfade) {
                crossfadeTrackInternal(
                    track = current,
                    index = s.currentIndex,
                    isMoodMixTrack = s.isPlayingMoodMixTrack,
                    outgoingTrack = current
                )
            } else {
                startTrackInternal(current, s.currentIndex, isMoodMixTrack = s.isPlayingMoodMixTrack)
            }
            return
        }

        // Mood Mix: plays instead of the queue without modifying queueItems
        if (s.moodMix.enabled && current != null && allLibraryTracks.isNotEmpty()) {
            val nextMoodTrack = s.moodMixPreview.firstOrNull()
                ?: computeMoodMixPreview(current, s.moodMix, s.sessionHistory).firstOrNull()
            if (nextMoodTrack != null) {
                if (useCrossfade) {
                    crossfadeTrackInternal(
                        track = nextMoodTrack,
                        index = s.currentIndex,
                        isMoodMixTrack = true,
                        outgoingTrack = current
                    )
                } else {
                    startTrackInternal(
                        track = nextMoodTrack,
                        index = s.currentIndex,
                        isMoodMixTrack = true
                    )
                }
                return
            }
        }

        // Mood Mix was just turned off after playing a Mood Mix track: resume from first song in queue
        if (!s.moodMix.enabled && s.isPlayingMoodMixTrack && q.isNotEmpty()) {
            launchTrack(0)
            return
        }

        if (q.isEmpty()) return

        // Dynamic Shuffle: pick random track from next X upcoming songs and move it into the next slot
        var workingQueue = q
        if (s.shuffleMode == ShuffleMode.DYNAMIC && workingQueue.size > s.currentIndex + 1) {
            workingQueue = QueueOperations.moveRandomFromWindowToNext(
                queue = workingQueue,
                currentIndex = s.currentIndex,
                windowSize = s.shuffleWindowSize
            )
            _state.update { it.copy(queueItems = workingQueue) }
        }

        // Repeat All: append finished track to end of queue so nothing is deleted
        if (s.queueRepeatMode == QueueRepeatMode.ALL && workingQueue.size > 1) {
            val (reordered, nextIdx) = QueueOperations.advanceWithRepeatAll(
                queue = workingQueue,
                currentIndex = s.currentIndex
            )
            _state.update { it.copy(queueItems = reordered) }
            launchTrack(nextIdx)
            return
        }

        // Repeat X: re-insert finished track at position X ahead instead of leaving it behind
        if (s.queueRepeatMode.windowSize > 0 && workingQueue.size > 1) {
            val (reordered, nextIdx) = QueueOperations.advanceWithRepeatX(
                queue = workingQueue,
                currentIndex = s.currentIndex,
                repeatNextX = s.queueRepeatMode.windowSize
            )
            _state.update { it.copy(queueItems = reordered) }
            launchTrack(nextIdx)
            return
        }

        val nextIdx = s.currentIndex + 1
        if (nextIdx < workingQueue.size) {
            launchTrack(nextIdx)
        } else if (s.loopMode == LoopMode.ALL) {
            launchTrack(0)
        }
    }

    fun previousTrack() {
        val s = _state.value
        val prevCrossfadeTrack = activeCrossfadeOutgoingTrack
        if (prevCrossfadeTrack != null && s.outgoingTrack != null) {
            val rewindTargetMs = (activeCrossfadeStartPosMs - 4_000L).coerceAtLeast(0L)
            startTrackInternal(
                track = prevCrossfadeTrack,
                index = activeCrossfadeOutgoingIndex,
                isMoodMixTrack = activeCrossfadeOutgoingIsMoodMix,
                autoPlay = s.isPlaying,
                initialSeekMs = rewindTargetMs
            )
            return
        }
        val pos = mediaController?.currentPosition ?: s.positionMs
        if (pos > 4000L) {
            seekTo(0L)
            return
        }
        val q = s.queueItems
        if (q.isEmpty()) return

        if (s.queueRepeatMode == QueueRepeatMode.ALL && s.currentIndex == 0 && q.size > 1) {
            val (reordered, prevIdx) = QueueOperations.previousWithRepeatAll(q, s.currentIndex)
            _state.update { it.copy(queueItems = reordered) }
            startTrackAt(prevIdx)
            return
        }

        if (s.queueRepeatMode.windowSize > 0 && s.currentIndex == 0 && q.size > 1) {
            val (reordered, prevIdx) = QueueOperations.previousWithRepeatX(
                queue = q,
                currentIndex = s.currentIndex,
                repeatNextX = s.queueRepeatMode.windowSize
            )
            _state.update { it.copy(queueItems = reordered) }
            startTrackAt(prevIdx)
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
        persistPlaybackState()
    }

    fun cycleShuffleMode() {
        _state.update {
            val next = if (it.shuffleMode == ShuffleMode.DYNAMIC) ShuffleMode.OFF else ShuffleMode.DYNAMIC
            it.copy(shuffleMode = next)
        }
        persistPlaybackState()
    }

    fun shuffleUpcomingQueue(): Int {
        var shuffledCount = 0
        _state.update { s ->
            val upcomingCount = (s.queueItems.size - (s.currentIndex + 1)).coerceAtLeast(0)
            if (upcomingCount < 2) return@update s
            shuffledCount = upcomingCount
            s.copy(queueItems = QueueOperations.shuffleUpcoming(s.queueItems, s.currentIndex))
        }
        if (shuffledCount >= 2) persistPlaybackState()
        return shuffledCount
    }

    fun setQueueRepeatMode(mode: QueueRepeatMode) {
        _state.update { it.copy(queueRepeatMode = mode) }
        persistPlaybackState()
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        _state.update { s ->
            if (fromIndex !in s.queueItems.indices || toIndex !in s.queueItems.indices) return@update s
            val currentUid = s.queueItems.getOrNull(s.currentIndex)?.uid
            val mutable = s.queueItems.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            val newCurIdx = mutable.indexOfFirst { it.uid == currentUid }.coerceAtLeast(0)
            s.copy(queueItems = mutable, currentIndex = newCurIdx)
        }
        persistPlaybackState()
    }

    fun removeQueueItem(index: Int) {
        val uid = _state.value.queueItems.getOrNull(index)?.uid ?: return
        removeQueueItems(setOf(uid))
    }

    fun moveSelectedQueueItems(selectedUids: Set<Long>, delta: Int) {
        if (selectedUids.isEmpty() || delta == 0) return
        _state.update { s ->
            val currentUid = s.queueItems.getOrNull(s.currentIndex)?.uid
            val updated = QueueOperations.moveSelectedItems(s.queueItems, selectedUids, delta)
            val newCurIdx = updated.indexOfFirst { it.uid == currentUid }.coerceAtLeast(0)
            s.copy(queueItems = updated, currentIndex = newCurIdx)
        }
        persistPlaybackState()
    }

    fun moveSelectedQueueItemsToNext(selectedUids: Set<Long>) {
        if (selectedUids.isEmpty()) return
        _state.update { s ->
            val currentUid = s.queueItems.getOrNull(s.currentIndex)?.uid
            val updated = QueueOperations.moveSelectedAfterCurrent(s.queueItems, s.currentIndex, selectedUids)
            val newCurIdx = updated.indexOfFirst { it.uid == currentUid }.coerceAtLeast(0)
            s.copy(queueItems = updated, currentIndex = newCurIdx)
        }
        persistPlaybackState()
    }

    fun moveQueueGroup(draggedUid: Long, selectedUids: Set<Long>, targetIndex: Int) {
        _state.update { s ->
            if (s.queueItems.size < 2) return@update s
            val currentUid = s.queueItems.getOrNull(s.currentIndex)?.uid
            val updated = QueueOperations.moveGroupToPosition(
                queue = s.queueItems,
                draggedUid = draggedUid,
                selectedUids = selectedUids,
                targetIndex = targetIndex
            )
            val newCurIdx = updated.indexOfFirst { it.uid == currentUid }.coerceAtLeast(0)
            s.copy(queueItems = updated, currentIndex = newCurIdx)
        }
        persistPlaybackState()
    }

    fun removeQueueItems(selectedUids: Set<Long>) {
        if (selectedUids.isEmpty()) return
        hasUserInteractedWithQueue = true
        val before = _state.value
        val currentUid = before.queueItems.getOrNull(before.currentIndex)?.uid
        val remaining = before.queueItems.filterNot { it.uid in selectedUids }
        if (remaining.size == before.queueItems.size) return

        if (remaining.isEmpty()) {
            mediaController?.stop()
            mediaController?.clearMediaItems()
            pendingTrackStart = null
            _state.update {
                it.copy(
                    queueItems = emptyList(),
                    currentTrack = null,
                    currentIndex = 0,
                    isPlaying = false,
                    positionMs = 0L,
                    durationMs = 0L
                )
            }
            persistPlaybackState(forcePositionMs = 0L)
            return
        }

        val currentRemoved = currentUid != null && currentUid in selectedUids
        val newCurIdx = if (currentRemoved) {
            before.currentIndex.coerceAtMost(remaining.lastIndex)
        } else {
            remaining.indexOfFirst { it.uid == currentUid }.coerceAtLeast(0)
        }

        _state.update { s ->
            s.copy(queueItems = remaining, currentIndex = newCurIdx)
        }

        if (currentRemoved) {
            startTrackAt(newCurIdx, autoPlay = before.isPlaying)
        } else {
            persistPlaybackState()
        }
    }

    fun removeQueueItemsByArtist(artist: String) {
        val uids = _state.value.queueItems
            .filter { it.track.artist.equals(artist, ignoreCase = true) }
            .map { it.uid }
            .toSet()
        removeQueueItems(uids)
    }

    fun setSpeedAndPitch(speed: Float, pitchSemitones: Int) {
        val steppedSpeed = ((speed.coerceIn(0.5f, 3.0f) * 20f).roundToInt() / 20f).coerceIn(0.5f, 3.0f)
        val clampedPitch = pitchSemitones.coerceIn(-12, 12)
        val cur = _state.value
        if (cur.speed == steppedSpeed && cur.pitchSemitones == clampedPitch) return
        _state.update { it.copy(speed = steppedSpeed, pitchSemitones = clampedPitch) }
        applyPlaybackParameters()
    }

    fun resetAudioEngine() {
        _state.update { it.copy(speed = 1.0f, pitchSemitones = 0) }
        mediaController?.sendCustomCommand(PlaybackService.CMD_RESET_AUDIO_ENGINE, Bundle.EMPTY)
    }

    private fun applyPlaybackParameters() {
        val controller = mediaController ?: return
        val s = _state.value
        val pitchFactor = 2.0.pow(s.pitchSemitones / 12.0).toFloat()
        controller.playbackParameters = PlaybackParameters(s.speed, pitchFactor)
    }

    fun updateEqualizer(enabled: Boolean, preset: String, bandsMb: List<Int>) {
        _state.update { it.copy(eqEnabled = enabled, eqPreset = preset, eqBandsMb = bandsMb) }
        sendEqCommand(enabled, bandsMb)
        preferences.update { it.copy(eqEnabled = enabled, eqPreset = preset, eqBandsMb = bandsMb) }
    }

    private fun sendEqCommand(enabled: Boolean, bandsMb: List<Int>) {
        val controller = mediaController ?: return
        val args = Bundle().apply {
            putBoolean(PlaybackService.EXTRA_EQ_ENABLED, enabled)
            putIntArray(PlaybackService.EXTRA_EQ_BANDS, bandsMb.toIntArray())
        }
        controller.sendCustomCommand(PlaybackService.CMD_UPDATE_EQ, args)
    }

    private fun sendFadeCommand(track: TrackEntity, positionMs: Long) {
        val controller = ensureConnectedController() ?: return
        val effectiveDurationMs = if (track.durationMs > 0L) {
            (track.durationMs - track.trimStartMs - track.trimEndMs).coerceAtLeast(0L)
        } else {
            0L
        }
        val args = Bundle().apply {
            putLong(PlaybackService.EXTRA_FADE_IN_MS, track.fadeInMs)
            putLong(PlaybackService.EXTRA_FADE_OUT_MS, track.fadeOutMs)
            putLong(PlaybackService.EXTRA_TRACK_DURATION_MS, effectiveDurationMs)
            putLong(PlaybackService.EXTRA_POSITION_MS, positionMs)
        }
        controller.sendCustomCommand(PlaybackService.CMD_UPDATE_FADE, args)
    }

    fun updateMoodMix(config: MoodMixConfig) {
        val wasEnabled = _state.value.moodMix.enabled
        if (!config.enabled) {
            moodMixSession = MoodMixSessionState()
        } else if (!wasEnabled) {
            val anchor = _state.value.currentTrack?.let { MoodMixEngine.computeTrackIntensity(it) } ?: -1f
            moodMixSession = MoodMixSessionState(stepCount = 0, anchorIntensity = anchor)
        }
        _state.update { s ->
            s.copy(
                moodMix = config,
                moodMixPreview = if (config.enabled) s.moodMixPreview else emptyList()
            )
        }
        if (config.enabled) {
            refreshMoodMixPreview(debounceMs = if (!wasEnabled) 0L else 80L)
        } else {
            moodMixPreviewJob?.cancel()
        }
        moodMixPrefsJob?.cancel()
        if (config.enabled != wasEnabled) {
            preferences.update { it.copy(moodMix = config) }
        } else {
            moodMixPrefsJob = scope.launch {
                delay(200L)
                preferences.update { it.copy(moodMix = config) }
            }
        }
    }

    fun updatePartyMode(enabled: Boolean, crossfadeSeconds: Int, bpmMatchEnabled: Boolean) {
        val clampedSec = crossfadeSeconds.coerceIn(2, 15)
        _state.update {
            it.copy(
                partyModeEnabled = enabled,
                partyCrossfadeSeconds = clampedSec,
                partyBpmMatchEnabled = bpmMatchEnabled
            )
        }
        preferences.update {
            it.copy(
                partyModeEnabled = enabled,
                partyCrossfadeSeconds = clampedSec,
                partyBpmMatchEnabled = bpmMatchEnabled
            )
        }
    }

    fun setSkipIntroOutroSilence(enabled: Boolean) {
        _state.update { it.copy(skipIntroOutroSilence = enabled) }
        sendSilenceSkipCommand(enabled)
        preferences.update { it.copy(skipIntroOutroSilence = enabled) }
    }

    private fun sendSilenceSkipCommand(enabled: Boolean) {
        val controller = mediaController ?: return
        val args = Bundle().apply {
            putBoolean(PlaybackService.EXTRA_SKIP_SILENCE, enabled)
        }
        controller.sendCustomCommand(PlaybackService.CMD_UPDATE_SILENCE_SKIP, args)
    }

    fun updateAudioGuard(replayGainEnabled: Boolean, hearingGuardMaxPercent: Int) {
        val clampedCap = hearingGuardMaxPercent.coerceIn(50, 100)
        preferences.update {
            it.copy(replayGainEnabled = replayGainEnabled, hearingGuardMaxPercent = clampedCap)
        }
        sendAudioGuardCommand(_state.value.currentTrack, replayGainEnabled, clampedCap)
    }

    private fun sendAudioGuardCommand(
        track: TrackEntity?,
        replayGainEnabled: Boolean = preferences.settings.value.replayGainEnabled,
        hearingGuardMaxPercent: Int = preferences.settings.value.hearingGuardMaxPercent
    ) {
        val controller = mediaController ?: return
        val rgLinear = if (replayGainEnabled && track != null && track.replayGainDb != 0f) {
            10.0.pow(track.replayGainDb / 20.0).toFloat().coerceIn(0.25f, 2.0f)
        } else {
            1.0f
        }
        val guardLinear = hearingGuardMaxPercent.coerceIn(50, 100) / 100f
        val total = (rgLinear * guardLinear).coerceIn(0.15f, 2.0f)
        val args = Bundle().apply {
            putFloat(PlaybackService.EXTRA_GAIN_MULTIPLIER, total)
        }
        controller.sendCustomCommand(PlaybackService.CMD_UPDATE_AUDIO_GUARD, args)
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _state.update { it.copy(sleepTimerRemainingSec = 0) }
            return
        }
        val totalSec = minutes * 60
        _state.update { it.copy(sleepTimerRemainingSec = totalSec) }
        sleepTimerJob = scope.launch {
            var rem = totalSec
            while (rem > 0 && isActive) {
                delay(1000L)
                rem--
                _state.update { it.copy(sleepTimerRemainingSec = rem) }
            }
            if (isActive) {
                mediaController?.pause()
                _state.update { it.copy(sleepTimerRemainingSec = 0) }
            }
        }
    }

    fun updateTrackTrimFade(trimStartMs: Long, trimEndMs: Long, fadeInMs: Long, fadeOutMs: Long) {
        val cur = _state.value.currentTrack ?: return
        var safeStart = trimStartMs.coerceAtLeast(0L)
        var safeEnd = trimEndMs.coerceAtLeast(0L)
        if (cur.durationMs > 0L) {
            val maxTotal = (cur.durationMs - 500L).coerceAtLeast(0L)
            if (safeStart + safeEnd > maxTotal) {
                safeStart = safeStart.coerceAtMost(maxTotal)
                safeEnd = (maxTotal - safeStart).coerceAtLeast(0L)
            }
        }
        val safeFadeIn = fadeInMs.coerceIn(0L, 10_000L)
        val safeFadeOut = fadeOutMs.coerceIn(0L, 10_000L)
        val updated = cur.copy(
            trimStartMs = safeStart,
            trimEndMs = safeEnd,
            fadeInMs = safeFadeIn,
            fadeOutMs = safeFadeOut
        )
        _state.update { s ->
            s.copy(
                currentTrack = updated,
                queueItems = s.queueItems.map { item ->
                    if (item.track.id == updated.id) item.copy(track = updated) else item
                }
            )
        }
        sendFadeCommand(updated, mediaController?.currentPosition ?: _state.value.positionMs)
        scope.launch(Dispatchers.IO) {
            dao.updateTrimFade(updated.id, safeStart, safeEnd, safeFadeIn, safeFadeOut)
        }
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
                if (dao.trackExists(track.id)) {
                    dao.insertPlayHistory(PlayHistoryEntity(trackId = track.id, playedAtMs = now, durationListenedMs = posMs))
                    dao.incrementPlayCount(track.id, now)
                }
            }
        }
    }

    fun release() {
        persistPlaybackState()
        progressJob?.cancel()
        crossfadeUiJob?.cancel()
        sleepTimerJob?.cancel()
        moodMixPreviewJob?.cancel()
        moodMixPrefsJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
        scope.cancel()
    }
}
