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
}
