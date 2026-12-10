package com.example.server

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.net.URLDecoder

/**
 * Memory-bounded, byte-exact KMP streaming parser for multipart/form-data file uploads.
 * Avoids loading uploaded files into RAM and reports whether each part reached a valid boundary
 * so truncated/corrupted uploads are never committed to disk.
 */
object MultipartStreamParser {

    data class UploadedPartMeta(
        val fieldName: String,
        val fileName: String?,
        val contentType: String?
    )

    interface PartSink {
        val outputStream: OutputStream
        fun commit()
        fun abort()
    }

    fun extractBoundary(contentTypeHeader: String?): String? {
        if (contentTypeHeader.isNullOrBlank()) return null
        val parts = contentTypeHeader.split(";")
        for (part in parts) {
            val trimmed = part.trim()
            if (trimmed.startsWith("boundary=", ignoreCase = true)) {
                return trimmed.substringAfter("=").trim().trim('"')
            }
        }
        return null
    }

    /**
     * Legacy helper kept for direct OutputStream callers/tests.
     */
    fun parseAndStream(
        input: InputStream,
        contentLength: Long,
        boundary: String,
        partStreamProvider: (meta: UploadedPartMeta) -> OutputStream?
    ): Int {
        return parseAndStreamAtomic(input, contentLength, boundary) { meta ->
            val out = partStreamProvider(meta) ?: return@parseAndStreamAtomic null
            object : PartSink {
                override val outputStream: OutputStream = out
                override fun commit() {
                    out.flush()
                    out.close()
                }
                override fun abort() {
                    try {
                        out.close()
                    } catch (_: Throwable) {
                    }
                }
            }
        }.savedCount
    }

    data class ParseResult(
        val savedCount: Int,
        val completedCleanly: Boolean
    )

    /**
     * Streams each file part into a [PartSink]. Commits a part ONLY if its closing boundary
     * was cleanly reached; otherwise aborts the sink so no truncated/corrupted file remains.
     */
    fun parseAndStreamAtomic(
        input: InputStream,
        contentLength: Long,
        boundary: String,
        sinkProvider: (meta: UploadedPartMeta) -> PartSink?
    ): ParseResult {
        val pushbackSize = 32 * 1024 + 16
        val limitedInput = PushbackInputStream(BoundedInputStream(input, contentLength), pushbackSize)
        val boundaryBytes = "--$boundary".toByteArray(Charsets.ISO_8859_1)
        val crlfBoundaryBytes = "\r\n--$boundary".toByteArray(Charsets.ISO_8859_1)
        val lpsBoundary = computeLps(boundaryBytes)
        val lpsCrlfBoundary = computeLps(crlfBoundaryBytes)

        if (!skipToPatternKmp(limitedInput, boundaryBytes, lpsBoundary)) {
            return ParseResult(savedCount = 0, completedCleanly = false)
        }

        val firstEnd = consumeBoundarySuffix(limitedInput) ?: return ParseResult(0, false)
        if (firstEnd) return ParseResult(savedCount = 0, completedCleanly = true)

        var filesSaved = 0
        while (true) {
            val headers = readPartHeaders(limitedInput) ?: return ParseResult(filesSaved, false)
            val disposition = headers["content-disposition"] ?: ""
            val fieldName = extractDispositionParam(disposition, "name") ?: "file"
            val fileName = extractDispositionFilename(disposition)
            val partMime = headers["content-type"] ?: "application/octet-stream"

            val sink = if (!fileName.isNullOrBlank()) {
                sinkProvider(UploadedPartMeta(fieldName, fileName, partMime))
            } else {
                null
            }

            val streamResult = try {
                streamUntilBoundaryKmp(
                    input = limitedInput,
                    crlfBoundary = crlfBoundaryBytes,
                    lps = lpsCrlfBoundary,
                    out = sink?.outputStream
                )
            } catch (t: Throwable) {
                sink?.abort()
                return ParseResult(filesSaved, false)
            }

            if (!streamResult.foundBoundary) {
                sink?.abort()
                return ParseResult(filesSaved, false)
            }

            if (sink != null) {
                try {
                    sink.commit()
                    filesSaved++
                } catch (_: Throwable) {
                    sink.abort()
                    return ParseResult(filesSaved, false)
                }
            }

            if (streamResult.isFinalBoundary) {
                return ParseResult(filesSaved, completedCleanly = true)
            }
        }
    }

    private fun consumeBoundarySuffix(input: PushbackInputStream): Boolean? {
        val b1 = input.read()
        if (b1 == -1) return null
        val b2 = input.read()
        if (b1 == '-'.code && b2 == '-'.code) {
            // Drain trailing CRLF if present
            val t1 = input.read()
            if (t1 == '\r'.code) {
                val t2 = input.read()
                if (t2 != '\n'.code && t2 != -1) input.unread(t2)
            } else if (t1 != '\n'.code && t1 != -1) {
                input.unread(t1)
            }
            return true
        }
        if (b1 == '\r'.code && b2 == '\n'.code) return false
        if (b1 == '\n'.code) {
            if (b2 != -1) input.unread(b2)
            return false
        }
        // Handle optional linear whitespace before CRLF per RFC 2046
        if (b1 == ' '.code || b1 == '\t'.code) {
            if (b2 != -1) input.unread(b2)
            while (true) {
                val c = input.read()
                if (c == -1) return null
                if (c == '\n'.code) return false
                if (c == '\r'.code) {
                    val next = input.read()
                    if (next != '\n'.code && next != -1) input.unread(next)
                    return false
                }
                if (c != ' '.code && c != '\t'.code) {
                    input.unread(c)
                    return false
                }
            }
        }
        if (b2 != -1) input.unread(b2)
        input.unread(b1)
        return false
    }

    private fun readPartHeaders(input: InputStream): Map<String, String>? {
        val headers = LinkedHashMap<String, String>()
        val lineBuf = ByteArrayOutputStream(256)
        while (true) {
            lineBuf.reset()
            var gotLine = false
            while (true) {
                val b = input.read()
                if (b == -1) break
                if (b == '\n'.code) {
                    gotLine = true
                    break
                }
                if (b != '\r'.code) {
                    lineBuf.write(b)
                }
            }
            if (!gotLine && lineBuf.size() == 0) return null
            val line = lineBuf.toString(Charsets.UTF_8.name())
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                headers[key] = value
            }
        }
        return headers
    }

    private fun computeLps(pattern: ByteArray): IntArray {
        val lps = IntArray(pattern.size)
        var len = 0
        var i = 1
        while (i < pattern.size) {
            if (pattern[i] == pattern[len]) {
                len++
                lps[i] = len
                i++
            } else if (len != 0) {
                len = lps[len - 1]
            } else {
                lps[i] = 0
                i++
            }
        }
        return lps
    }

    private fun skipToPatternKmp(input: InputStream, pattern: ByteArray, lps: IntArray): Boolean {
        var matched = 0
        while (true) {
            val raw = input.read()
            if (raw == -1) return false
            val b = raw.toByte()
            while (matched > 0 && b != pattern[matched]) {
                matched = lps[matched - 1]
            }
            if (b == pattern[matched]) {
                matched++
                if (matched == pattern.size) return true
            }
        }
    }

    private data class BoundaryStreamResult(
        val foundBoundary: Boolean,
        val isFinalBoundary: Boolean
    )

    /**
     * High-throughput KMP boundary scanner that streams confirmed non-boundary bytes
     * in bulk blocks into [out] without per-byte allocations or arraycopy.
     */
    private fun streamUntilBoundaryKmp(
        input: PushbackInputStream,
        crlfBoundary: ByteArray,
        lps: IntArray,
        out: OutputStream?
    ): BoundaryStreamResult {
        val patLen = crlfBoundary.size
        val chunk = ByteArray(32 * 1024)
        var matched = 0
        val firstByte = crlfBoundary[0]

        while (true) {
            val read = input.read(chunk)
            if (read == -1) {
                return BoundaryStreamResult(foundBoundary = false, isFinalBoundary = true)
            }
            var i = 0
            while (i < read) {
                if (matched == 0) {
                    val start = i
                    while (i < read && chunk[i] != firstByte) {
                        i++
                    }
                    if (i > start) {
                        out?.write(chunk, start, i - start)
                    }
                    if (i < read) {
                        matched = 1
                        i++
                        if (matched == patLen) {
                            val remaining = read - i
                            if (remaining > 0) input.unread(chunk, i, remaining)
                            val isFinal = consumeBoundarySuffix(input) ?: return BoundaryStreamResult(false, true)
                            return BoundaryStreamResult(foundBoundary = true, isFinalBoundary = isFinal)
                        }
                    }
                } else {
                    val b = chunk[i]
                    if (b == crlfBoundary[matched]) {
                        matched++
                        i++
                        if (matched == patLen) {
                            val remaining = read - i
                            if (remaining > 0) input.unread(chunk, i, remaining)
                            val isFinal = consumeBoundarySuffix(input) ?: return BoundaryStreamResult(false, true)
                            return BoundaryStreamResult(foundBoundary = true, isFinalBoundary = isFinal)
                        }
                    } else {
                        val nextMatched = lps[matched - 1]
                        val emitLen = matched - nextMatched
                        if (emitLen > 0) {
                            out?.write(crlfBoundary, 0, emitLen)
                        }
                        matched = nextMatched
                        // Re-evaluate chunk[i] against new matched in next loop pass
                    }
                }
            }
        }
    }

    private fun extractDispositionFilename(disposition: String): String? {
        val extRegex = Regex("""(?:^|[;\s])filename\*\s*=\s*(?:UTF-8|utf-8)''([^;\r\n]+)""")
        extRegex.find(disposition)?.groupValues?.getOrNull(1)?.let { encoded ->
            return try {
                URLDecoder.decode(encoded.trim().trim('"'), "UTF-8")
            } catch (_: Throwable) {
                encoded
            }
        }
        return extractDispositionParam(disposition, "filename")
    }

    private fun extractDispositionParam(header: String, key: String): String? {
        val quotedRegex = Regex("""(?:^|[;\s])$key\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
        quotedRegex.find(header)?.groupValues?.getOrNull(1)?.let { return it }
        val unquotedRegex = Regex("""(?:^|[;\s])$key\s*=\s*([^;\s]+)""", RegexOption.IGNORE_CASE)
        return unquotedRegex.find(header)?.groupValues?.getOrNull(1)
    }

    private class BoundedInputStream(
        private val delegate: InputStream,
        private var remaining: Long
    ) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0) return -1
            val b = delegate.read()
            if (b != -1) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val count = delegate.read(b, off, toRead)
            if (count > 0) remaining -= count
            return count
        }
    }
}
