package com.codeforge.codeforge

import com.codeforge.codeforge.data.media.StreamingFileBody
import okhttp3.MediaType.Companion.toMediaType
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Pruebas del cuerpo de subida por streaming y de su contrato de no repetición. */
class StreamingFileBodyTest {
    @get:Rule val temporary = TemporaryFolder()

    /** Verifica bytes exactos, progreso creciente y marca de cuerpo de un solo uso. */
    @Test
    fun uploadStreamsExactBytesWithMonotonicProgressAndCannotBeReplayed() {
        val bytes = ByteArray(50_000) { (it % 251).toByte() }
        val file = temporary.newFile().apply { writeBytes(bytes) }
        val progress = mutableListOf<Int>()
        val body = StreamingFileBody(file, "video/mp4".toMediaType()) { progress += it }
        val sink = Buffer()
        body.writeTo(sink)
        assertEquals(bytes.size.toLong(), body.contentLength())
        assertEquals("video/mp4", body.contentType().toString())
        assertArrayEquals(bytes, sink.readByteArray())
        assertEquals(100, progress.last())
        assertTrue(progress.zipWithNext().all { (a, b) -> a <= b })
        assertTrue(body.isOneShot())
    }
}
