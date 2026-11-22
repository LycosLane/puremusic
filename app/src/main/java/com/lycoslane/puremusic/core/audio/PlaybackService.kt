package com.lycoslane.puremusic.core.audio

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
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

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    companion object {
        private const val TAG = "PlaybackService"

        const val ACTION_UPDATE_EQ = "com.lycoslane.puremusic.ACTION_UPDATE_EQ"
        const val ACTION_UPDATE_FADE = "com.lycoslane.puremusic.ACTION_UPDATE_FADE"
        const val ACTION_UPDATE_SILENCE_SKIP = "com.lycoslane.puremusic.ACTION_UPDATE_SILENCE_SKIP"

        const val EXTRA_EQ_ENABLED = "eq_enabled"
        const val EXTRA_EQ_BANDS = "eq_bands"
        const val EXTRA_FADE_IN_MS = "fade_in_ms"
        const val EXTRA_FADE_OUT_MS = "fade_out_ms"
        const val EXTRA_TRACK_DURATION_MS = "track_duration_ms"
        const val EXTRA_POSITION_MS = "position_ms"
        const val EXTRA_SKIP_SILENCE = "skip_intro_outro_silence"

        val CMD_UPDATE_EQ = SessionCommand(ACTION_UPDATE_EQ, Bundle.EMPTY)
        val CMD_UPDATE_FADE = SessionCommand(ACTION_UPDATE_FADE, Bundle.EMPTY)
        val CMD_UPDATE_SILENCE_SKIP = SessionCommand(ACTION_UPDATE_SILENCE_SKIP, Bundle.EMPTY)
    }

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private val fadeAudioProcessor = FadeAudioProcessor()
    private val eqManager = EqualizerManager()

    private var eqEnabled = false
    private var eqBandsMb: List<Int> = listOf(0, 0, 0, 0, 0)
    private var transientErrorRetryCount = 0

    override fun onCreate() {
        super.onCreate()

        val prefs = AppPreferences(this).settings.value
        eqEnabled = prefs.eqEnabled
        eqBandsMb = prefs.eqBandsMb
        fadeAudioProcessor.skipIntroOutroSilence = prefs.skipIntroOutroSilence

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                // Keep software SonicAudioProcessor (enableAudioTrackPlaybackParams = false) for smooth
                // speed/pitch changes, while preserving float output when FadeAudioProcessor is bypassed.
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(false)
                    .setAudioProcessors(arrayOf(fadeAudioProcessor))
                    .build()
            }
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000,
                30_000,
                500,
                1_000
            )
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (eqEnabled && audioSessionId > 0) {
                    eqManager.attachToSession(audioSessionId, true, eqBandsMb)
                } else {
                    eqManager.release()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!eqEnabled) {
                    eqManager.release()
                } else if (isPlaying) {
                    eqManager.attachToSession(player.audioSessionId, true, eqBandsMb)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    transientErrorRetryCount = 0
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w(TAG, "Playback error: ${error.errorCodeName}", error)
                if (transientErrorRetryCount < 1 && player.currentMediaItem != null) {
                    transientErrorRetryCount++
                    player.prepare()
                    player.play()
                }
            }
        })
        exoPlayer = player

        val forwardingPlayer = object : ForwardingPlayer(player) {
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
                fadeAudioProcessor.resetForNewMediaItem(0L)
                super.setMediaItem(mediaItem)
            }

            override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) {
                val pos = if (startPositionMs != C.TIME_UNSET && startPositionMs >= 0L) startPositionMs else 0L
                fadeAudioProcessor.resetForNewMediaItem(pos)
                super.setMediaItem(mediaItem, startPositionMs)
            }

            override fun seekToNext() {
                (applicationContext as? PureMusicApplication)?.playerController?.nextTrack(userSkipped = true)
            }

            override fun seekToNextMediaItem() {
                (applicationContext as? PureMusicApplication)?.playerController?.nextTrack(userSkipped = true)
            }

            override fun seekToPrevious() {
                (applicationContext as? PureMusicApplication)?.playerController?.previousTrack()
            }

            override fun seekToPreviousMediaItem() {
                (applicationContext as? PureMusicApplication)?.playerController?.previousTrack()
            }
        }

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, forwardingPlayer)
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
                            .build()
                        MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                            .setAvailableSessionCommands(sessionCommands)
                            .build()
                    } else {
                        // External controllers (Notification, Android Auto, Bluetooth/AVRCP) get transport
                        // controls only; item replacement and custom DSP commands remain app-internal.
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
                                eqManager.release()
                            } else {
                                val sessionId = exoPlayer?.audioSessionId ?: 0
                                if (sessionId > 0) {
                                    eqManager.attachToSession(sessionId, true, eqBandsMb)
                                } else {
                                    eqManager.applySettings(true, eqBandsMb)
                                }
                            }
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        ACTION_UPDATE_FADE -> {
                            fadeAudioProcessor.updateTrackConfig(
                                fadeInMs = args.getLong(EXTRA_FADE_IN_MS, 0L),
                                fadeOutMs = args.getLong(EXTRA_FADE_OUT_MS, 0L),
                                trackDurationMs = args.getLong(EXTRA_TRACK_DURATION_MS, 0L),
                                positionMs = args.getLong(EXTRA_POSITION_MS, 0L)
                            )
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        ACTION_UPDATE_SILENCE_SKIP -> {
                            fadeAudioProcessor.skipIntroOutroSilence = args.getBoolean(EXTRA_SKIP_SILENCE, false)
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                    }
                    return super.onCustomCommand(session, controller, customCommand, args)
                }
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        eqManager.release()
        mediaSession?.run {
            player.release()
            release()
        }
        exoPlayer = null
        mediaSession = null
        super.onDestroy()
    }
}
