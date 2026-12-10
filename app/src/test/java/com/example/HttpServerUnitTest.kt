package com.example

import com.example.server.MultipartStreamParser
import com.example.server.SessionManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlin.random.Random

class HttpServerUnitTest {

    @Test
    fun multipartStreamParser_streamsMultipleFilesAccurately() {
        val boundary = "----WebKitFormBoundaryTest123"
        val body = (
            "--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"file\"; filename=\"alpha.txt\"\r\n" +
                "Content-Type: text/plain\r\n\r\n" +
                "Hello MultiServer!" +
                "\r\n--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"file\"; filename=\"beta.bin\"\r\n" +
                "Content-Type: application/octet-stream\r\n\r\n" +
                "1234567890" +
                "\r\n--$boundary--\r\n"
            ).toByteArray(Charsets.UTF_8)

        val captured = LinkedHashMap<String, ByteArrayOutputStream>()
        val count = MultipartStreamParser.parseAndStream(
            input = ByteArrayInputStream(body),
            contentLength = body.size.toLong(),
            boundary = boundary
        ) { meta ->
            val out = ByteArrayOutputStream()
            captured[meta.fileName!!] = out
            out
        }

        assertEquals(2, count)
        assertEquals("Hello MultiServer!", captured["alpha.txt"]?.toString(Charsets.UTF_8.name()))
        assertEquals("1234567890", captured["beta.bin"]?.toString(Charsets.UTF_8.name()))
    }

    @Test
    fun multipartStreamParser_preservesExactBinaryBytesWithEmbeddedPartialBoundaries() {
        val boundary = "----WebKitFormBoundaryABABAC99"
        val rng = Random(42)
        val binaryPayload = ByteArray(256 * 1024).also { rng.nextBytes(it) }
        // Inject partial boundaries and full byte spectrum 0x00..0xFF inside payload
        val trickyInsert = "\r\n------WebKitFormBoundaryABAB\r\n--not-end\r\n\u0000\u00ff".toByteArray(Charsets.ISO_8859_1)
        System.arraycopy(trickyInsert, 0, binaryPayload, 1024, trickyInsert.size)
        for (b in 0..255) {
            binaryPayload[32 * 1024 - 10 + b] = b.toByte()
        }

        val headerPart = (
            "--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"file\"; filename=\"relatório_foto.jpg\"\r\n" +
                "Content-Type: image/jpeg\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)
        val emptyHeaderPart = (
            "\r\n--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"file\"; filename=\"vazio.bin\"\r\n" +
                "Content-Type: application/octet-stream\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)
        val endPart = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)

        val fullBody = ByteArrayOutputStream().apply {
            write(headerPart)
            write(binaryPayload)
            write(emptyHeaderPart)
            write(endPart)
        }.toByteArray()

        val committed = LinkedHashMap<String, ByteArray>()
        val result = MultipartStreamParser.parseAndStreamAtomic(
            input = ByteArrayInputStream(fullBody),
            contentLength = fullBody.size.toLong(),
            boundary = boundary
        ) { meta ->
            val buf = ByteArrayOutputStream()
            object : MultipartStreamParser.PartSink {
                override val outputStream: OutputStream = buf
                override fun commit() {
                    committed[meta.fileName!!] = buf.toByteArray()
                }
                override fun abort() {
                    committed.remove(meta.fileName)
                }
            }
        }

        assertTrue(result.completedCleanly)
        assertEquals(2, result.savedCount)
        assertArrayEquals(binaryPayload, committed["relatório_foto.jpg"])
        assertEquals(0, committed["vazio.bin"]?.size)
    }

    @Test
    fun multipartStreamParser_abortsTruncatedUploadWithoutSavingCorruptedFile() {
        val boundary = "----WebKitFormBoundaryTrunc"
        val partialBody = (
            "--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"file\"; filename=\"broken.zip\"\r\n" +
                "Content-Type: application/zip\r\n\r\n" +
                "PK\u0003\u0004partial-zip-payload-without-closing-boundary"
            ).toByteArray(Charsets.ISO_8859_1)

        var committed = false
        var aborted = false
        val result = MultipartStreamParser.parseAndStreamAtomic(
            input = ByteArrayInputStream(partialBody),
            contentLength = partialBody.size.toLong(),
            boundary = boundary
        ) {
            val buf = ByteArrayOutputStream()
            object : MultipartStreamParser.PartSink {
                override val outputStream: OutputStream = buf
                override fun commit() { committed = true }
                override fun abort() { aborted = true }
            }
        }

        assertFalse(result.completedCleanly)
        assertEquals(0, result.savedCount)
        assertFalse(committed)
        assertTrue(aborted)
    }

    @Test
    fun sessionManager_createsValidatesAndRevokesTokens() {
        val manager = SessionManager()
        val s1 = manager.createSession("192.168.1.25", "Mozilla/5.0 (Windows NT 10.0) Chrome/120.0")
        val s2 = manager.createSession("192.168.1.30", "Mozilla/5.0 (iPhone) Safari/605.1")

        assertNotEquals(s1.token, s2.token)
        assertEquals(2, manager.sessionsFlow.value.size)

        val touched = manager.validateAndTouch(s1.token, "192.168.1.25")
        assertNotNull(touched)
        assertEquals(2, touched!!.requestCount)

        manager.revokeSession(s1.token)
        assertNull(manager.validateAndTouch(s1.token))
        assertEquals(1, manager.sessionsFlow.value.size)

        manager.revokeAllSessions()
        assertEquals(0, manager.sessionsFlow.value.size)
    }
}
