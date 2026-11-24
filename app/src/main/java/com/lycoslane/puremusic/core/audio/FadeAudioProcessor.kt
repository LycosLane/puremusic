package com.lycoslane.puremusic.core.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.min

/**
 * Applies smooth non-destructive Fade-In / Fade-Out and optional Intro/Outro-only
 * silence skipping to 16-bit PCM audio without altering the original file on disk or
 * cutting artistic pauses in the middle of a song.
 */
@UnstableApi
class FadeAudioProcessor : BaseAudioProcessor() {

    companion object {
        private const val INTRO_WINDOW_MS = 15_000L
        private const val OUTRO_WINDOW_MS = 15_000L
        private const val SILENCE_THRESHOLD_PCM16 = 320 // ~ -40 dBFS
    }

    @Volatile var fadeInMs: Long = 0L
    @Volatile var fadeOutMs: Long = 0L
    @Volatile var trackDurationMs: Long = 0L
    @Volatile var skipIntroOutroSilence: Boolean = false
    @Volatile var gainMultiplier: Float = 1.0f

    @Volatile private var basePositionMs: Long = 0L
    @Volatile private var processedSamplesSinceBase: Long = 0L
    @Volatile private var introSoundDetected: Boolean = false

    fun isEffectNeeded(): Boolean =
        fadeInMs > 0L || fadeOutMs > 0L || skipIntroOutroSilence || abs(gainMultiplier - 1.0f) > 0.005f

    fun resetForNewMediaItem(startPositionMs: Long = 0L) {
        val safePos = startPositionMs.coerceAtLeast(0L)
        this.basePositionMs = safePos
        this.processedSamplesSinceBase = 0L
        this.introSoundDetected = safePos >= INTRO_WINDOW_MS
    }

    fun updateTrackConfig(
        fadeInMs: Long,
        fadeOutMs: Long,
        trackDurationMs: Long,
        positionMs: Long
    ) {
        this.fadeInMs = fadeInMs
        this.fadeOutMs = fadeOutMs
        this.trackDurationMs = trackDurationMs
        this.basePositionMs = positionMs.coerceAtLeast(0L)
        this.processedSamplesSinceBase = 0L
        this.introSoundDetected = positionMs >= INTRO_WINDOW_MS
    }

    fun updatePosition(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        this.basePositionMs = safePos
        this.processedSamplesSinceBase = 0L
        this.introSoundDetected = safePos >= INTRO_WINDOW_MS
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun onFlush() {
        processedSamplesSinceBase = 0L
    }

    override fun onReset() {
        basePositionMs = 0L
        processedSamplesSinceBase = 0L
        introSoundDetected = false
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(1)
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val frameBytes = channels * 2
        val frames = remaining / frameBytes

        val fiMs = fadeInMs
        val foMs = fadeOutMs
        val totalMs = trackDurationMs
        val trimSilence = skipIntroOutroSilence
        val gainMult = gainMultiplier

        if (fiMs <= 0L && foMs <= 0L && !trimSilence && abs(gainMult - 1.0f) <= 0.005f) {
            val outputBuffer = replaceOutputBuffer(remaining)
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            processedSamplesSinceBase += frames
            return
        }

        val outputBuffer = replaceOutputBuffer(remaining)
        val startPosMs = basePositionMs + (processedSamplesSinceBase * 1000L / sampleRate)
        val tempSamples = ShortArray(channels)

        for (f in 0 until frames) {
            val posMs = startPosMs + (f * 1000L / sampleRate)
            var peak = 0
            for (ch in 0 until channels) {
                val s = inputBuffer.short
                tempSamples[ch] = s
                val a = abs(s.toInt())
                if (a > peak) peak = a
            }

            if (trimSilence) {
                val inIntro = !introSoundDetected && posMs < INTRO_WINDOW_MS
                val inOutro = totalMs > OUTRO_WINDOW_MS && posMs > (totalMs - OUTRO_WINDOW_MS)
                if (peak > SILENCE_THRESHOLD_PCM16) {
                    if (inIntro) introSoundDetected = true
                } else if (inIntro || inOutro) {
                    // Drop silent frame in intro or outro window
                    continue
                }
            }

            var fadeGain = 1.0f
            if (fiMs > 0L && posMs < fiMs) {
                fadeGain = min(fadeGain, (posMs.toFloat() / fiMs.toFloat()).coerceIn(0f, 1f))
            }
            if (foMs > 0L && totalMs > foMs && posMs in (totalMs - foMs)..(totalMs + 2_000L)) {
                val rem = (totalMs - posMs).coerceAtLeast(0L)
                fadeGain = min(fadeGain, (rem.toFloat() / foMs.toFloat()).coerceIn(0f, 1f))
            }
            val totalGain = fadeGain * gainMult

            for (ch in 0 until channels) {
                val sample = tempSamples[ch]
                val scaled = if (abs(totalGain - 1.0f) > 0.001f) {
                    (sample * totalGain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                } else {
                    sample
                }
                outputBuffer.putShort(scaled)
            }
        }
        processedSamplesSinceBase += frames
        outputBuffer.flip()
    }
}
