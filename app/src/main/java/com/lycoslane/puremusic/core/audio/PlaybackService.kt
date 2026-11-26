package com.lycoslane.puremusic.core.audio

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.lycoslane.puremusic.MainActivity
import com.lycoslane.puremusic.PureMusicApplication
import com.lycoslane.puremusic.core.preferences.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    companion object {
        private const val TAG = "PlaybackService"

        const val ACTION_UPDATE_EQ = "com.lycoslane.puremusic.ACTION_UPDATE_EQ"
        const val ACTION_UPDATE_FADE = "com.lycoslane.puremusic.ACTION_UPDATE_FADE"
        const val ACTION_UPDATE_SILENCE_SKIP = "com.lycoslane.puremusic.ACTION_UPDATE_SILENCE_SKIP"
        const val ACTION_UPDATE_AUDIO_GUARD = "com.lycoslane.puremusic.ACTION_UPDATE_AUDIO_GUARD"
        const val ACTION_CROSSFADE_NEXT = "com.lycoslane.puremusic.ACTION_CROSSFADE_NEXT"
        const val ACTION_CANCEL_CROSSFADE = "com.lycoslane.puremusic.ACTION_CANCEL_CROSSFADE"
        const val ACTION_RESET_AUDIO_ENGINE = "com.lycoslane.puremusic.ACTION_RESET_AUDIO_ENGINE"

        const val EXTRA_EQ_ENABLED = "eq_enabled"
        const val EXTRA_EQ_BANDS = "eq_bands"
        const val EXTRA_FADE_IN_MS = "fade_in_ms"
        const val EXTRA_FADE_OUT_MS = "fade_out_ms"
        const val EXTRA_TRACK_DURATION_MS = "track_duration_ms"
        const val EXTRA_POSITION_MS = "position_ms"
        const val EXTRA_SKIP_SILENCE = "skip_intro_outro_silence"
        const val EXTRA_GAIN_MULTIPLIER = "gain_multiplier"

        const val EXTRA_MEDIA_URI = "media_uri"
        const val EXTRA_TITLE = "title"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_ALBUM = "album"
        const val EXTRA_COVER_PATH = "cover_path"
        const val EXTRA_TRIM_START_MS = "trim_start_ms"
        const val EXTRA_TRIM_END_MS = "trim_end_ms"
        const val EXTRA_CROSSFADE_MS = "crossfade_ms"
        const val EXTRA_INITIAL_SPEED = "initial_speed"
        const val EXTRA_TARGET_SPEED = "target_speed"
        const val EXTRA_PITCH_FACTOR = "pitch_factor"

        val CMD_UPDATE_EQ = SessionCommand(ACTION_UPDATE_EQ, Bundle.EMPTY)
        val CMD_UPDATE_FADE = SessionCommand(ACTION_UPDATE_FADE, Bundle.EMPTY)
        val CMD_UPDATE_SILENCE_SKIP = SessionCommand(ACTION_UPDATE_SILENCE_SKIP, Bundle.EMPTY)
        val CMD_UPDATE_AUDIO_GUARD = SessionCommand(ACTION_UPDATE_AUDIO_GUARD, Bundle.EMPTY)
        val CMD_CROSSFADE_NEXT = SessionCommand(ACTION_CROSSFADE_NEXT, Bundle.EMPTY)
        val CMD_CANCEL_CROSSFADE = SessionCommand(ACTION_CANCEL_CROSSFADE, Bundle.EMPTY)
        val CMD_RESET_AUDIO_ENGINE = SessionCommand(ACTION_RESET_AUDIO_ENGINE, Bundle.EMPTY)
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null

    private lateinit var activeDeck: ExoPlayer
    private var standbyDeck: ExoPlayer? = null
    private var outgoingDeck: ExoPlayer? = null
    private val deckProcessors = mutableMapOf<ExoPlayer, FadeAudioProcessor>()
    private val deckEqualizers = mutableMapOf<ExoPlayer, EqualizerManager>()

    private var eqEnabled = false
    private var eqBandsMb: List<Int> = listOf(0, 0, 0, 0, 0)
    private var skipIntroOutroSilence = false
    private var currentGainMultiplier = 1.0f
    private var transientErrorRetryCount = 0
    private var crossfadeJob: Job? = null

    private val musicAudioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
    }

    override fun onCreate() {
        super.onCreate()

        val prefs = AppPreferences(this).settings.value
        eqEnabled = prefs.eqEnabled
        eqBandsMb = prefs.eqBandsMb
        skipIntroOutroSilence = prefs.skipIntroOutroSilence
        if (prefs.hearingGuardMaxPercent < 100) {
            currentGainMultiplier = (prefs.hearingGuardMaxPercent / 100f).coerceIn(0.15f, 1.0f)
        }

        activeDeck = createDeck(handleAudioFocus = true)

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, wrapDeck(activeDeck))
            .setSessionActivity(sessionActivityIntent)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo
                ): MediaSession.ConnectionResult {
                    val isOwnApp = controller.uid == Process.myUid() || controller.packageName == packageName
                    val isTrustedSystem = session.isMediaNotificationController(controller) ||
                        session.isAutoCompanionController(controller)

                    return if (isOwnApp) {
                        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                            .add(CMD_UPDATE_EQ)
                            .add(CMD_UPDATE_FADE)
                            .add(CMD_UPDATE_SILENCE_SKIP)
                            .add(CMD_UPDATE_AUDIO_GUARD)
                            .add(CMD_CROSSFADE_NEXT)
                            .add(CMD_CANCEL_CROSSFADE)
                            .add(CMD_RESET_AUDIO_ENGINE)
                            .build()
                        MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                            .setAvailableSessionCommands(sessionCommands)
                            .build()
                    } else {
                        val builder = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                            .remove(Player.COMMAND_SET_MEDIA_ITEM)
                            .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                        if (!isTrustedSystem) {
                            builder.remove(Player.COMMAND_SET_SPEED_AND_PITCH)
                        }
                        MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                            .setAvailablePlayerCommands(builder.build())
                            .setAvailableSessionCommands(SessionCommands.EMPTY)
                            .build()
                    }
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle
                ): ListenableFuture<SessionResult> {
                    val isOwnApp = controller.uid == Process.myUid() || controller.packageName == packageName
                    if (!isOwnApp) {
                        return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
                    }
                    when (customCommand.customAction) {
                        ACTION_UPDATE_EQ -> {
                            eqEnabled = args.getBoolean(EXTRA_EQ_ENABLED, false)
                            eqBandsMb = args.getIntArray(EXTRA_EQ_BANDS)?.toList() ?: listOf(0, 0, 0, 0, 0)
                            if (!eqEnabled) {
                                deckEqualizers.values.forEach { it.release() }
                            } else {
                                syncDeckEqualizer(activeDeck)
                                outgoingDeck?.let { syncDeckEqualizer(it) }
                            }
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        ACTION_UPDATE_FADE -> {
                            deckProcessors[activeDeck]?.updateTrackConfig(
                                fadeInMs = args.getLong(EXTRA_FADE_IN_MS, 0L),
                                fadeOutMs = args.getLong(EXTRA_FADE_OUT_MS, 0L),
                                trackDurationMs = args.getLong(EXTRA_TRACK_DURATION_MS, 0L),
                                positionMs = args.getLong(EXTRA_POSITION_MS, 0L)
                            )
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        ACTION_UPDATE_SILENCE_SKIP -> {
                            skipIntroOutroSilence = args.getBoolean(EXTRA_SKIP_SILENCE, false)
                            deckProcessors.values.forEach { it.skipIntroOutroSilence = skipIntroOutroSilence }
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        ACTION_UPDATE_AUDIO_GUARD -> {
                            currentGainMultiplier = args.getFloat(EXTRA_GAIN_MULTIPLIER, 1.0f).coerceIn(0.15f, 2.0f)
                            deckProcessors.values.forEach { it.gainMultiplier = currentGainMultiplier }
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        ACTION_CROSSFADE_NEXT -> {
                            startCrossfadeToNext(args)
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        ACTION_CANCEL_CROSSFADE -> {
                            cancelActiveCrossfade()
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        ACTION_RESET_AUDIO_ENGINE -> {
                            resetAudioEngine()
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                    }
                    return super.onCustomCommand(session, controller, customCommand, args)
                }
            })
            .build()
    }

    private fun syncDeckEqualizer(deck: ExoPlayer) {
        val manager = deckEqualizers.getOrPut(deck) { EqualizerManager() }
        if (!eqEnabled) {
            manager.release()
            return
        }
        val sessionId = deck.audioSessionId
        if (sessionId > 0) {
            manager.attachToSession(sessionId, true, eqBandsMb)
        } else {
            manager.applySettings(true, eqBandsMb)
        }
    }

    private fun createDeck(handleAudioFocus: Boolean): ExoPlayer {
        val processor = FadeAudioProcessor().apply {
            skipIntroOutroSilence = this@PlaybackService.skipIntroOutroSilence
            gainMultiplier = this@PlaybackService.currentGainMultiplier
        }
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(false)
                    .setAudioProcessors(arrayOf(processor))
                    .build()
            }
        }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 30_000, 500, 1_000)
            .build()

        val deck = ExoPlayer.Builder(this, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(musicAudioAttributes, handleAudioFocus)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        deckProcessors[deck] = processor
        deckEqualizers[deck] = EqualizerManager()

        deck.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (deck !== activeDeck && deck !== outgoingDeck) return
                syncDeckEqualizer(deck)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (deck !== activeDeck && deck !== outgoingDeck) return
                if (!eqEnabled) {
                    deckEqualizers[deck]?.release()
                } else if (isPlaying) {
                    syncDeckEqualizer(deck)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (deck !== activeDeck) return
                if (playbackState == Player.STATE_READY) {
                    transientErrorRetryCount = 0
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (deck !== activeDeck) return
                Log.w(TAG, "Playback error: ${error.errorCodeName}", error)
                if (transientErrorRetryCount < 1 && deck.currentMediaItem != null) {
                    transientErrorRetryCount++
                    deck.prepare()
                    deck.play()
                }
            }
        })
        return deck
    }

    private fun wrapDeck(player: ExoPlayer): ForwardingPlayer {
        return object : ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> true
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun setMediaItem(mediaItem: MediaItem) {
                cancelActiveCrossfade()
                transientErrorRetryCount = 0
                deckProcessors[player]?.clearCrossfade()
                deckProcessors[player]?.resetForNewMediaItem(0L)
                super.setMediaItem(mediaItem)
            }

            override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) {
                cancelActiveCrossfade()
                transientErrorRetryCount = 0
                val pos = if (startPositionMs != C.TIME_UNSET && startPositionMs >= 0L) startPositionMs else 0L
                deckProcessors[player]?.clearCrossfade()
                deckProcessors[player]?.resetForNewMediaItem(pos)
                super.setMediaItem(mediaItem, startPositionMs)
            }

            override fun seekTo(positionMs: Long) {
                deckProcessors[player]?.updatePosition(positionMs)
                super.seekTo(positionMs)
            }

            override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
                deckProcessors[player]?.updatePosition(positionMs)
                super.seekTo(mediaItemIndex, positionMs)
            }

            override fun pause() {
                cancelActiveCrossfade()
                super.pause()
            }

            override fun stop() {
                cancelActiveCrossfade()
                super.stop()
            }

            override fun seekToNext() {
                cancelActiveCrossfade()
                (applicationContext as? PureMusicApplication)?.playerController?.nextTrack(userSkipped = true)
            }

            override fun seekToNextMediaItem() {
                cancelActiveCrossfade()
                (applicationContext as? PureMusicApplication)?.playerController?.nextTrack(userSkipped = true)
            }

            override fun seekToPrevious() {
                cancelActiveCrossfade()
                (applicationContext as? PureMusicApplication)?.playerController?.previousTrack()
            }

            override fun seekToPreviousMediaItem() {
                cancelActiveCrossfade()
                (applicationContext as? PureMusicApplication)?.playerController?.previousTrack()
            }
        }
    }

    private fun cancelActiveCrossfade() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        val out = outgoingDeck
        if (out != null) {
            out.volume = 0f
            out.stop()
            out.clearMediaItems()
            deckProcessors[out]?.clearCrossfade()
            deckEqualizers[out]?.release()
            out.volume = 1f
            out.setAudioAttributes(musicAudioAttributes, false)
            standbyDeck = out
            outgoingDeck = null
        }
        deckProcessors[activeDeck]?.clearCrossfade()
        activeDeck.volume = 1f
    }

    private fun resetAudioEngine() {
        cancelActiveCrossfade()
        deckEqualizers.values.forEach { it.release() }
        deckEqualizers.clear()
        val oldDeck = activeDeck
        val oldProcessor = deckProcessors[oldDeck]
        val savedFadeIn = oldProcessor?.fadeInMs ?: 0L
        val savedFadeOut = oldProcessor?.fadeOutMs ?: 0L
        val savedDuration = oldProcessor?.trackDurationMs ?: 0L
        val item = oldDeck.currentMediaItem
        val pos = oldDeck.currentPosition.coerceAtLeast(0L)
        val wasPlaying = oldDeck.playWhenReady

        val newDeck = createDeck(handleAudioFocus = true)
        activeDeck = newDeck
        mediaSession?.player = wrapDeck(newDeck)

        deckProcessors.remove(oldDeck)
        oldDeck.release()
        standbyDeck?.let { standby ->
            deckProcessors.remove(standby)
            standby.release()
            standbyDeck = null
        }

        newDeck.playbackParameters = PlaybackParameters.DEFAULT
        deckProcessors[newDeck]?.updateTrackConfig(
            fadeInMs = savedFadeIn,
            fadeOutMs = savedFadeOut,
            trackDurationMs = savedDuration,
            positionMs = pos
        )
        if (item != null) {
            newDeck.setMediaItem(item, pos)
            newDeck.prepare()
            newDeck.playWhenReady = wasPlaying
        }
        syncDeckEqualizer(newDeck)
    }

    private fun startCrossfadeToNext(args: Bundle) {
        val uriString = args.getString(EXTRA_MEDIA_URI) ?: return
        val title = args.getString(EXTRA_TITLE).orEmpty()
        val artist = args.getString(EXTRA_ARTIST).orEmpty()
        val album = args.getString(EXTRA_ALBUM).orEmpty()
        val coverPath = args.getString(EXTRA_COVER_PATH)
        val trimStartMs = args.getLong(EXTRA_TRIM_START_MS, 0L)
        val trimEndMs = args.getLong(EXTRA_TRIM_END_MS, 0L)
        val durationMs = args.getLong(EXTRA_TRACK_DURATION_MS, 0L)
        val fadeInMs = args.getLong(EXTRA_FADE_IN_MS, 0L)
        val fadeOutMs = args.getLong(EXTRA_FADE_OUT_MS, 0L)
        val crossfadeMs = args.getLong(EXTRA_CROSSFADE_MS, 10_000L).coerceIn(2_000L, 15_000L)
        val initialSpeed = args.getFloat(EXTRA_INITIAL_SPEED, 1.0f).coerceIn(0.5f, 3.0f)
        val targetSpeed = args.getFloat(EXTRA_TARGET_SPEED, 1.0f).coerceIn(0.5f, 3.0f)
        val pitchFactor = args.getFloat(EXTRA_PITCH_FACTOR, 1.0f).coerceIn(0.25f, 4.0f)

        cancelActiveCrossfade()

        val incoming = standbyDeck ?: createDeck(handleAudioFocus = false)
        standbyDeck = null
        val outgoing = activeDeck
        outgoingDeck = outgoing
        activeDeck = incoming

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
        if (!coverPath.isNullOrBlank()) {
            val file = File(coverPath)
            if (file.exists()) {
                metadataBuilder.setArtworkUri(Uri.fromFile(file))
            }
        }

        val itemBuilder = MediaItem.Builder()
            .setUri(Uri.parse(uriString))
            .setMediaMetadata(metadataBuilder.build())
        if (trimStartMs > 0L || trimEndMs > 0L) {
            val endMs = if (trimEndMs > 0L && durationMs > trimEndMs) durationMs - trimEndMs else C.TIME_END_OF_SOURCE
            if (endMs == C.TIME_END_OF_SOURCE || endMs > trimStartMs) {
                itemBuilder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(trimStartMs)
                        .setEndPositionMs(endMs)
                        .build()
                )
            }
        }

        val effectiveDurationMs = if (durationMs > 0L) {
            (durationMs - trimStartMs - trimEndMs).coerceAtLeast(0L)
        } else {
            0L
        }

        // Arm sample-accurate DSP fade-in on incoming before decoding starts (gain = 0.0 on sample 0)
        // so AudioTrack.setVolume() is never stepped during playback.
        deckProcessors[incoming]?.apply {
            updateTrackConfig(
                fadeInMs = fadeInMs,
                fadeOutMs = fadeOutMs,
                trackDurationMs = effectiveDurationMs,
                positionMs = 0L
            )
            startCrossfadeIn(crossfadeMs)
        }

        outgoing.setAudioAttributes(musicAudioAttributes, false)
        incoming.setAudioAttributes(musicAudioAttributes, true)
        outgoing.volume = 1f
        incoming.volume = 1f
        incoming.playbackParameters = PlaybackParameters(initialSpeed, pitchFactor)
        incoming.setMediaItem(itemBuilder.build())
        incoming.prepare()
        incoming.play()
        syncDeckEqualizer(incoming)

        mediaSession?.player = wrapDeck(incoming)

        crossfadeJob = serviceScope.launch {
            // Wait briefly for incoming deck to reach STATE_READY so both DSP ramps stay in sync
            // and outgoing does not fade out prematurely while incoming is still opening the file.
            val waitStart = SystemClock.elapsedRealtime()
            while (isActive &&
                incoming.playbackState != Player.STATE_READY &&
                incoming.playbackState != Player.STATE_ENDED &&
                SystemClock.elapsedRealtime() - waitStart < 1_200L
            ) {
                delay(10L)
            }

            // Start sample-accurate DSP fade-out on outgoing deck
            deckProcessors[outgoing]?.startCrossfadeOut(crossfadeMs)

            // Wait full crossfade duration + 250ms silence drain so AudioTrack outputs pure 0s before stop()
            delay(crossfadeMs + 250L)

            outgoing.stop()
            outgoing.clearMediaItems()
            deckProcessors[outgoing]?.clearCrossfade()
            deckEqualizers[outgoing]?.release()
            outgoing.volume = 1f
            outgoing.setAudioAttributes(musicAudioAttributes, false)
            standbyDeck = outgoing
            outgoingDeck = null

            if (abs(initialSpeed - targetSpeed) > 0.005f) {
                val steps = 25
                for (step in 1..steps) {
                    if (!isActive || incoming !== activeDeck || !incoming.isPlaying) break
                    val t = step.toFloat() / steps.toFloat()
                    val interpolated = initialSpeed + (targetSpeed - initialSpeed) * t
                    incoming.playbackParameters = PlaybackParameters(interpolated, pitchFactor)
                    delay(200L)
                }
                if (incoming === activeDeck) {
                    incoming.playbackParameters = PlaybackParameters(targetSpeed, pitchFactor)
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        crossfadeJob?.cancel()
        serviceScope.cancel()
        deckEqualizers.values.forEach { it.release() }
        deckEqualizers.clear()
        outgoingDeck?.release()
        outgoingDeck = null
        standbyDeck?.release()
        standbyDeck = null
        mediaSession?.release()
        mediaSession = null
        activeDeck.release()
        deckProcessors.clear()
        super.onDestroy()
    }
}
