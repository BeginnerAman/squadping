package com.squadping.app.ui

import com.squadping.app.model.SquadMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrPayloadTest {

    @Test
    fun encodeAndParse_preservesChannelCodeAndMode() {
        val payload = QrPayloadCodec.encode("ride 42", SquadMode.RIDE_AND_TREK)
        val parsed = QrPayloadCodec.parse(payload)
        assertNotNull(parsed)
        assertEquals("RIDE42", parsed!!.squadCode)
        assertEquals(SquadMode.RIDE_AND_TREK, parsed.mode)
    }

    @Test
    fun parse_acceptsPlainCodeAndRejectsJunk() {
        val plain = QrPayloadCodec.parse("trip-09")
        assertNotNull(plain)
        assertEquals("TRIP-09", plain!!.squadCode)
        assertNull(plain.mode)

        assertNull(QrPayloadCodec.parse(""))
        assertNull(QrPayloadCodec.parse("https://example.com/some-very-long-random-url-path"))
        assertNull(QrPayloadCodec.parse("SQUADPING:1:X:INVALID_MODE")?.mode)
    }

    @Test
    fun createQrMatrix_generatesValidSquareMatrix() {
        val matrix = QrPayloadCodec.createQrMatrix("SQUADPING:1:CREW-77:FRIENDS_HANGOUT", size = 45)
        assertNotNull(matrix)
        assertTrue(matrix!!.width >= 21)
        assertEquals(matrix.width, matrix.height)
    }
}
