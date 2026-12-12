package app.vitune.android.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceDownloadsTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun recognizesWebmAudio() {
        val head = bytes(0x1A, 0x45, 0xDF, 0xA3, 0x9F, 0x42, 0x86, 0x81, 0x01, 0x42, 0xF7, 0x81)
        assertEquals("webm" to "audio/webm", audioType(head, head.size))
    }

    @Test
    fun recognizesMp4Audio() {
        val head = bytes(0x00, 0x00, 0x00, 0x18) + "ftypdash".toByteArray(Charsets.US_ASCII)
        assertEquals("m4a" to "audio/mp4", audioType(head, head.size))
    }

    @Test
    fun unknownOrShortDataFallsBackToM4a() {
        assertEquals("m4a" to "audio/mp4", audioType(bytes(0x1A, 0x45), 2))
        assertEquals("m4a" to "audio/mp4", audioType(ByteArray(12), 12))
    }

    @Test
    fun fileNamesAreSafe() {
        assertEquals("AC_DC - Back in Black", "AC/DC - Back in Black".safeFileName())
        assertEquals("Quem_ Eu_", "Quem? Eu*".safeFileName())
        assertEquals("Evidências", "  Evidências.  ".safeFileName())
        assertEquals("musica", " ... ".safeFileName())
        assertTrue("x".repeat(500).safeFileName().length <= 120)
    }
}
