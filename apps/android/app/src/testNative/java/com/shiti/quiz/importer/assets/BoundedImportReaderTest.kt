package com.shiti.quiz.importer.assets

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class BoundedImportReaderTest {
    @Test fun shortStreamIsReturnedAndClosed() {
        val input = TrackingInputStream(byteArrayOf(1, 2))

        assertArrayEquals(byteArrayOf(1, 2), BoundedImportReader.readBytes(input, 4))
        assertTrue(input.closed)
    }

    @Test fun streamAtTheLimitIsReturnedAndClosed() {
        val input = TrackingInputStream(byteArrayOf(1, 2, 3, 4))

        assertArrayEquals(byteArrayOf(1, 2, 3, 4), BoundedImportReader.readBytes(input, 4))
        assertEquals(4, input.bytesRead)
        assertTrue(input.closed)
    }

    @Test fun oversizedStreamStopsAfterOneByteBeyondTheLimitAndCloses() {
        val input = TrackingInputStream(ByteArray(100) { it.toByte() })

        assertThrows(BoundedImportReader.FileTooLargeException::class.java) {
            BoundedImportReader.readBytes(input, 4)
        }
        assertEquals(5, input.bytesRead)
        assertTrue(input.closed)
    }

    private class TrackingInputStream(bytes: ByteArray) : ByteArrayInputStream(bytes) {
        var bytesRead = 0
        var closed = false
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            super.read(buffer, offset, length).also { if (it > 0) bytesRead += it }
        override fun read(): Int = super.read().also { if (it >= 0) bytesRead++ }
        override fun close() { closed = true; super.close() }
    }
}
