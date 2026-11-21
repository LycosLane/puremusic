package com.lycoslane.puremusic.core.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.min

/**
 * Applies smooth non-destructive Fade-In and Fade-Out to 16-bit PCM audio
 * without altering the original file on disk.
 */
@UnstableApi
class FadeAudioProcessor : BaseAudioProcessor() {

    @Volatile var fadeInMs: Long = 0L
    @Volatile var fadeOutMs: Long = 0L
    @Volatile var trackDurationMs: Long = 0L
    @Volatile var currentPositionMs: Long = 0L

    private var processedSamples: Long = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun onFlush() {
        processedSamples = 0L
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(1)
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)

        val fiMs = fadeInMs
        val foMs = fadeOutMs
        val totalMs = trackDurationMs

        if (fiMs <= 0L && foMs <= 0L) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val frameBytes = channels * 2
        val frames = remaining / frameBytes
        val basePosMs = currentPositionMs + (processedSamples * 1000L / sampleRate)

        for (f in 0 until frames) {
            val posMs = basePosMs + (f * 1000L / sampleRate)
            var gain = 1.0f
            if (fiMs > 0L && posMs < fiMs) {
                gain = min(gain, (posMs.toFloat() / fiMs.toFloat()).coerceIn(0f, 1f))
            }
            if (foMs > 0L && totalMs > foMs && posMs > (totalMs - foMs)) {
                val rem = (totalMs - posMs).coerceAtLeast(0L)
                gain = min(gain, (rem.toFloat() / foMs.toFloat()).coerceIn(0f, 1f))
            }

            for (ch in 0 until channels) {
                val sample = inputBuffer.short
                val scaled = (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                outputBuffer.putShort(scaled)
            }
        }
        processedSamples += frames
        outputBuffer.flip()
    }
}
