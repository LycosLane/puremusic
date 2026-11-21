package com.lycoslane.puremusic.core.local

import com.lycoslane.puremusic.core.network.OnlineMetadataClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

class TagAndNetworkHardeningTest {

    @Test
    fun onlineMetadataClientRejectsNonHttpsAndUntrustedHosts() {
        assertTrue(OnlineMetadataClient.isAllowedArtworkUrl("https://is1-ssl.mzstatic.com/image/thumb/Music/600x600bb.jpg"))
        assertTrue(OnlineMetadataClient.isAllowedArtworkUrl("https://itunes.apple.com/search?term=test"))
        assertFalse(OnlineMetadataClient.isAllowedArtworkUrl("http://is1-ssl.mzstatic.com/image.jpg"))
        assertFalse(OnlineMetadataClient.isAllowedArtworkUrl("https://evil.example.com/image.jpg"))
        assertFalse(OnlineMetadataClient.isAllowedArtworkUrl("http://127.0.0.1:8080/secret"))
    }

    @Test
    fun readBoundedBytesEnforcesLimit() {
        val data = ByteArray(1024) { 42 }
        val ok = OnlineMetadataClient.readBoundedBytes(ByteArrayInputStream(data), 1024)
        assertArrayEquals(data, ok)

        val tooBig = OnlineMetadataClient.readBoundedBytes(ByteArrayInputStream(data), 512)
        assertNull(tooBig)
    }

    @Test
    fun parseExistingId3PreservesUntouchedFramesAndFindsAudioOffset() {
        val tempFile = File.createTempFile("test_id3_", ".mp3")
        try {
            val frames = ByteArrayOutputStream()
            // TIT2 frame (should be skipped because it's in overwrittenTextFrameIds)
            val tit2Payload = byteArrayOf(3) + "Old Title".toByteArray(Charsets.UTF_8)
            frames.write("TIT2".toByteArray(Charsets.ISO_8859_1))
            frames.write( byteArrayOf(0, 0, 0, tit2Payload.size.toByte(), 0, 0) )
            frames.write(tit2Payload)

            // USLT frame (lyrics - should be preserved!)
            val usltPayload = byteArrayOf(3, 'e'.code.toByte(), 'n'.code.toByte(), 'g'.code.toByte(), 0) +
                "Sample Lyrics".toByteArray(Charsets.UTF_8)
            frames.write("USLT".toByteArray(Charsets.ISO_8859_1))
            frames.write(byteArrayOf(0, 0, 0, usltPayload.size.toByte(), 0, 0))
            frames.write(usltPayload)

            val body = frames.toByteArray()
            val header = byteArrayOf(
                'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
                3, 0, 0,
                0, 0, ((body.size shr 7) and 0x7F).toByte(), (body.size and 0x7F).toByte()
            )
            val fakeAudio = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x64.toByte())
            tempFile.writeBytes(header + body + fakeAudio)

            val (audioOffset, preserved) = DirectTagWriter.parseExistingId3(tempFile, preserveApic = true)
            assertEquals((10 + body.size).toLong(), audioOffset)
            assertEquals(1, preserved.size)
            assertEquals("USLT", String(preserved[0], 0, 4, Charsets.ISO_8859_1))
        } finally {
            tempFile.delete()
        }
    }
}
