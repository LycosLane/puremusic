package com.lycoslane.puremusic.core.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Applies smooth, sample-accurate non-destructive Fade-In / Fade-Out, DSP Crossfade
 * envelopes, ReplayGain / Hearing Guard scaling, and optional Intro/Outro-only
 * silence skipping to 16-bit PCM audio without altering the original file on disk
 * or introducing AudioTrack.setVolume() zipper noise.
 */
@UnstableApi
class FadeAudioProcessor : BaseAudioProcessor() {

    companion object {
        private const val INTRO_WINDOW_MS = 15_000L
        private const val OUTRO_WINDOW_MS = 15_000L
        private const val OUTRO_SILENCE_HOLD_MS = 120L
        private const val SILENCE_THRESHOLD_PCM16 = 320 // ~ -40 dBFS
    }

    private enum class CrossfadeMode { NONE, FADE_IN, FADE_OUT }

    @Volatile var fadeInMs: Long = 0L
    @Volatile var fadeOutMs: Long = 0L
    @Volatile var trackDurationMs: Long = 0L
    @Volatile var skipIntroOutroSilence: Boolean = false
    @Volatile var gainMultiplier: Float = 1.0f

    @Volatile private var basePositionMs: Long = 0L
    @Volatile private var processedSamplesSinceBase: Long = 0L
    @Volatile private var introSoundDetected: Boolean = false
    @Volatile private var consecutiveOutroSilentFrames: Long = 0L

    private val crossfadeLock = Any()
    @Volatile private var crossfadeMode: CrossfadeMode = CrossfadeMode.NONE
    @Volatile private var crossfadeDurationMs: Long = 0L
    @Volatile private var crossfadeSampleIndex: Long = 0L
    @Volatile private var crossfadeHoldSilence: Boolean = false

    fun isEffectNeeded(): Boolean =
        fadeInMs > 0L ||
            fadeOutMs > 0L ||
            skipIntroOutroSilence ||
            abs(gainMultiplier - 1.0f) > 0.005f ||
            crossfadeMode != CrossfadeMode.NONE ||
            crossfadeHoldSilence

    fun startCrossfadeIn(durationMs: Long) {
        synchronized(crossfadeLock) {
            crossfadeMode = CrossfadeMode.FADE_IN
            crossfadeDurationMs = durationMs.coerceAtLeast(1L)
            crossfadeSampleIndex = 0L
            crossfadeHoldSilence = false
        }
    }

    fun startCrossfadeOut(durationMs: Long) {
        synchronized(crossfadeLock) {
            crossfadeMode = CrossfadeMode.FADE_OUT
            crossfadeDurationMs = durationMs.coerceAtLeast(1L)
            crossfadeSampleIndex = 0L
            crossfadeHoldSilence = false
        }
    }

    fun clearCrossfade() {
        synchronized(crossfadeLock) {
            crossfadeMode = CrossfadeMode.NONE
            crossfadeDurationMs = 0L
            crossfadeSampleIndex = 0L
            crossfadeHoldSilence = false
        }
    }

    fun resetForNewMediaItem(startPositionMs: Long = 0L) {
        val safePos = startPositionMs.coerceAtLeast(0L)
        this.basePositionMs = safePos
        this.processedSamplesSinceBase = 0L
        this.introSoundDetected = safePos >= INTRO_WINDOW_MS
        this.consecutiveOutroSilentFrames = 0L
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
        this.consecutiveOutroSilentFrames = 0L
    }

    fun updatePosition(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        this.basePositionMs = safePos
        this.processedSamplesSinceBase = 0L
        this.introSoundDetected = safePos >= INTRO_WINDOW_MS
        this.consecutiveOutroSilentFrames = 0L
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun onFlush() {
        processedSamplesSinceBase = 0L
        consecutiveOutroSilentFrames = 0L
    }

    override fun onReset() {
        basePositionMs = 0L
        processedSamplesSinceBase = 0L
        introSoundDetected = false
        consecutiveOutroSilentFrames = 0L
        clearCrossfade()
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

        var cfMode: CrossfadeMode
        var cfDurationMs: Long
        var cfSampleIdx: Long
        var cfHoldSilence: Boolean
        synchronized(crossfadeLock) {
            cfMode = crossfadeMode
            cfDurationMs = crossfadeDurationMs
            cfSampleIdx = crossfadeSampleIndex
            cfHoldSilence = crossfadeHoldSilence
        }

        if (fiMs <= 0L &&
            foMs <= 0L &&
            !trimSilence &&
            abs(gainMult - 1.0f) <= 0.005f &&
            cfMode == CrossfadeMode.NONE &&
            !cfHoldSilence
        ) {
            val outputBuffer = replaceOutputBuffer(remaining)
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            processedSamplesSinceBase += frames
            return
        }

        val outputBuffer = replaceOutputBuffer(remaining)
        val baseSample = (basePositionMs * sampleRate) / 1000L
        val startSample = baseSample + processedSamplesSinceBase
        val fadeInSamples = (fiMs * sampleRate) / 1000L
        val fadeOutSamples = (foMs * sampleRate) / 1000L
        val totalSamples = (totalMs * sampleRate) / 1000L
        val fadeOutStartSample = totalSamples - fadeOutSamples
        val fadeOutGraceEndSample = totalSamples + (2L * sampleRate)
        val introWindowSamples = (INTRO_WINDOW_MS * sampleRate) / 1000L
        val outroWindowSamples = (OUTRO_WINDOW_MS * sampleRate) / 1000L
        val outroSilenceHoldFrames = ((OUTRO_SILENCE_HOLD_MS * sampleRate) / 1000L).coerceAtLeast(1L)
        val totalCfSamples = if (cfMode != CrossfadeMode.NONE) {
            ((cfDurationMs * sampleRate) / 1000L).coerceAtLeast(1L)
        } else {
            1L
        }

        val tempSamples = ShortArray(channels)
        val initialCfMode = cfMode

        for (f in 0 until frames) {
            val samplePos = startSample + f
            var peak = 0
            for (ch in 0 until channels) {
                val s = inputBuffer.short
                tempSamples[ch] = s
                val a = abs(s.toInt())
                if (a > peak) peak = a
            }

            if (trimSilence) {
                val inIntro = !introSoundDetected && samplePos < introWindowSamples
                val inOutro = totalSamples > outroWindowSamples && samplePos > (totalSamples - outroWindowSamples)
                if (peak > SILENCE_THRESHOLD_PCM16) {
                    if (inIntro) introSoundDetected = true
                    consecutiveOutroSilentFrames = 0L
                } else if (inIntro) {
                    continue
                } else if (inOutro) {
                    consecutiveOutroSilentFrames++
                    if (consecutiveOutroSilentFrames >= outroSilenceHoldFrames) {
                        continue
                    }
                } else {
                    consecutiveOutroSilentFrames = 0L
                }
            }

            var fadeGain = 1.0f
            if (fadeInSamples > 0L && samplePos < fadeInSamples) {
                fadeGain = min(fadeGain, (samplePos.toFloat() / fadeInSamples.toFloat()).coerceIn(0f, 1f))
            }
            if (fadeOutSamples > 0L && totalSamples > fadeOutSamples && samplePos in fadeOutStartSample..fadeOutGraceEndSample) {
                val rem = (totalSamples - samplePos).coerceAtLeast(0L)
                fadeGain = min(fadeGain, (rem.toFloat() / fadeOutSamples.toFloat()).coerceIn(0f, 1f))
            }

            val crossfadeGain = when {
                cfHoldSilence -> 0f
                cfMode == CrossfadeMode.FADE_IN -> {
                    val p = (cfSampleIdx.toFloat() / totalCfSamples.toFloat()).coerceIn(0f, 1f)
                    val g = PartyMixCalculator.equalPowerGains(p).second
                    cfSampleIdx++
                    if (cfSampleIdx >= totalCfSamples) {
                        cfMode = CrossfadeMode.NONE
                    }
                    g
                }
                cfMode == CrossfadeMode.FADE_OUT -> {
                    val p = (cfSampleIdx.toFloat() / totalCfSamples.toFloat()).coerceIn(0f, 1f)
                    val g = PartyMixCalculator.equalPowerGains(p).first
                    cfSampleIdx++
                    if (cfSampleIdx >= totalCfSamples) {
                        cfMode = CrossfadeMode.NONE
                        cfHoldSilence = true
                    }
                    g
                }
                else -> 1.0f
            }

            val totalGain = fadeGain * crossfadeGain * gainMult

            for (ch in 0 until channels) {
                val sample = tempSamples[ch]
                val scaled = when {
                    totalGain <= 0.00001f -> 0
                    abs(totalGain - 1.0f) > 0.0005f -> {
                        (sample * totalGain).roundToInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    }
                    else -> sample.toInt()
                }
                outputBuffer.putShort(scaled.toShort())
            }
        }

        if (initialCfMode != CrossfadeMode.NONE) {
            synchronized(crossfadeLock) {
                // Only commit progress if no new crossfade command replaced it mid-buffer
                if (crossfadeMode == initialCfMode && crossfadeDurationMs == cfDurationMs) {
                    crossfadeMode = cfMode
                    crossfadeSampleIndex = cfSampleIdx
                    crossfadeHoldSilence = cfHoldSilence
                }
            }
        }

        processedSamplesSinceBase += frames
        outputBuffer.flip()
    }
}

