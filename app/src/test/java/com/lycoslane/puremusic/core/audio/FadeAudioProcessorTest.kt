package com.lycoslane.puremusic.core.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

@UnstableApi
class FadeAudioProcessorTest {

    @Test
    fun acceptsPcm16WhenInitiallyInactiveSoMidTrackTogglesWork() {
        val processor = FadeAudioProcessor()
        assertFalse(processor.isEffectNeeded())
        val pcm16 = AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)
        assertEquals(pcm16, processor.configure(pcm16))
        processor.flush()

        // Passthrough when inactive
        val input = ByteBuffer.allocateDirect(4).order(ByteOrder.LITTLE_ENDIAN)
        input.putShort(12000).putShort((-12000).toShort())
        input.flip()
        processor.queueInput(input)
        val out = processor.output
        assertEquals(12000.toShort(), out.short)
        assertEquals((-12000).toShort(), out.short)

        // Mid-track toggle takes effect without reconfigure
        processor.gainMultiplier = 0.5f
        val input2 = ByteBuffer.allocateDirect(4).order(ByteOrder.LITTLE_ENDIAN)
        input2.putShort(12000).putShort((-12000).toShort())
        input2.flip()
        processor.queueInput(input2)
        val out2 = processor.output
        assertEquals(6000.toShort(), out2.short)
        assertEquals((-6000).toShort(), out2.short)
    }

    @Test
    fun activatesWhenFadeOrSilenceSkipEnabledAndNeverMutesPastVbrDuration() {
        val processor = FadeAudioProcessor()
        processor.updateTrackConfig(
            fadeInMs = 0L,
            fadeOutMs = 1_000L,
            trackDurationMs = 10_000L,
            positionMs = 13_000L
        )
        assertTrue(processor.isEffectNeeded())
        val pcm16 = AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)
        assertEquals(pcm16, processor.configure(pcm16))
        processor.flush()

        val input = ByteBuffer.allocateDirect(8).order(ByteOrder.LITTLE_ENDIAN)
        input.putShort(10000).putShort(10000).putShort(10000).putShort(10000)
        input.flip()

        processor.queueInput(input)
        val out = processor.output
        assertEquals(10000.toShort(), out.short)
    }

    @Test
    fun resetForNewMediaItemPreservesFadeSettingsWhileResettingPosition() {
        val processor = FadeAudioProcessor()
        processor.updateTrackConfig(
            fadeInMs = 500L,
            fadeOutMs = 500L,
            trackDurationMs = 120_000L,
            positionMs = 60_000L
        )
        processor.resetForNewMediaItem(0L)
        assertTrue(processor.isEffectNeeded())
    }

    @Test
    fun gainMultiplierAppliesReplayGainAndHearingGuardWithoutClipping() {
        val processor = FadeAudioProcessor().apply {
            gainMultiplier = 0.5f
        }
        assertTrue(processor.isEffectNeeded())
        val pcm16 = AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)
        assertEquals(pcm16, processor.configure(pcm16))
        processor.flush()

        val input = ByteBuffer.allocateDirect(8).order(ByteOrder.LITTLE_ENDIAN)
        input.putShort(20000).putShort((-20000).toShort()).putShort(10000).putShort((-10000).toShort())
        input.flip()

        processor.queueInput(input)
        val out = processor.output
        assertEquals(10000.toShort(), out.short)
        assertEquals((-10000).toShort(), out.short)
    }

    @Test
    fun crossfadeInRampsSmoothlyFromZeroToUnityPerSample() {
        val processor = FadeAudioProcessor()
        processor.startCrossfadeIn(durationMs = 100L) // 100 frames at 1000 Hz
        assertTrue(processor.isEffectNeeded())
        val pcm16 = AudioProcessor.AudioFormat(1000, 1, C.ENCODING_PCM_16BIT)
        assertEquals(pcm16, processor.configure(pcm16))
        processor.flush()

        val frames = 120
        val input = ByteBuffer.allocateDirect(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) { input.putShort(20000) }
        input.flip()

        processor.queueInput(input)
        val out = processor.output
        val samples = ShortArray(frames) { out.short }

        // First sample must start at exact 0 (no pop-in click)
        assertEquals(0.toShort(), samples[0])
        // Midpoint should be smoothly ramped around ~40-50% of 20000
        assertTrue("Midpoint sample=${samples[50]}", samples[50] in 7000..11000)
        // After crossfade completes (frame >= 100), full unity amplitude
        assertEquals(20000.toShort(), samples[105])
        // Check adjacent sample steps are small (no coarse zipper jumps)
        for (i in 1 until frames) {
            val diff = kotlin.math.abs(samples[i].toInt() - samples[i - 1].toInt())
            assertTrue("Step discontinuity at frame $i: diff=$diff", diff <= 600)
        }
    }

    @Test
    fun crossfadeOutRampsToZeroAndHoldsDigitalSilenceUntilCleared() {
        val processor = FadeAudioProcessor()
        processor.startCrossfadeOut(durationMs = 100L) // 100 frames at 1000 Hz
        assertTrue(processor.isEffectNeeded())
        val pcm16 = AudioProcessor.AudioFormat(1000, 1, C.ENCODING_PCM_16BIT)
        assertEquals(pcm16, processor.configure(pcm16))
        processor.flush()

        val frames = 120
        val input = ByteBuffer.allocateDirect(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) { input.putShort(20000) }
        input.flip()

        processor.queueInput(input)
        val out = processor.output
        val samples = ShortArray(frames) { out.short }

        // Starts at full amplitude
        assertEquals(20000.toShort(), samples[0])
        // Ends at exact digital silence and holds silence past durationMs
        assertEquals(0.toShort(), samples[100])
        assertEquals(0.toShort(), samples[119])

        // Clearing crossfade restores passthrough
        processor.clearCrossfade()
        val input2 = ByteBuffer.allocateDirect(2).order(ByteOrder.LITTLE_ENDIAN)
        input2.putShort(15000).flip()
        processor.queueInput(input2)
        assertEquals(15000.toShort(), processor.output.short)
    }

    @Test
    fun outroSilenceSkipDoesNotDropBriefZeroCrossingsInQuietMusic() {
        val processor = FadeAudioProcessor().apply {
            skipIntroOutroSilence = true
            updateTrackConfig(
                fadeInMs = 0L,
                fadeOutMs = 0L,
                trackDurationMs = 30_000L,
                positionMs = 20_000L // inside last 15s outro window
            )
        }
        val pcm16 = AudioProcessor.AudioFormat(1000, 1, C.ENCODING_PCM_16BIT)
        assertEquals(pcm16, processor.configure(pcm16))
        processor.flush()

        // 50ms of quiet/zero samples (< 120ms hold) must NOT be dropped
        val frames = 50
        val input = ByteBuffer.allocateDirect(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) { input.putShort(100) }
        input.flip()

        processor.queueInput(input)
        assertEquals(frames * 2, processor.output.remaining())
    }
}
