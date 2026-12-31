package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.util.FilenameSanitizer
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset

/**
 * Picks a safe, unique output filename for a direct HTTP download. Server
 * headers and extension payloads are untrusted: path components are
 * stripped and [FilenameSanitizer] always runs.
 */
object DirectFileName {

    const val FALLBACK_NAME = "download"

    private val EXTENDED_FILENAME =
        Regex("""(?:^|;)\s*filename\*\s*=\s*([^;]+)""", RegexOption.IGNORE_CASE)
    private val PLAIN_FILENAME =
        Regex("""(?:^|;)\s*filename\s*=\s*(?:"((?:\\.|[^"])*)"|([^;]*))""", RegexOption.IGNORE_CASE)
    private val WINDOWS_RESERVED =
        Regex("""^(con|prn|aux|nul|com[1-9]|lpt[1-9])$""", RegexOption.IGNORE_CASE)

    /**
     * Priority: Content-Disposition, then the extension's suggested name,
     * then the URL path, then [FALLBACK_NAME].
     */
    fun resolve(
        contentDisposition: String?,
        url: String,
        suggestedName: String? = null,
    ): String {
        val candidates = listOf(
            contentDisposition?.let(::filenameFromContentDisposition),
            suggestedName,
            DirectFileDetector.fileNameFromUrl(url),
        )
        return candidates.firstNotNullOfOrNull(::clean) ?: FALLBACK_NAME
    }

    /** Extracts a filename from a Content-Disposition header value. */
    fun filenameFromContentDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        EXTENDED_FILENAME.find(header)?.groupValues?.get(1)?.trim()?.trim('"')
            ?.let(::decodeExtended)
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }
        val match = PLAIN_FILENAME.find(header) ?: return null
        val raw = match.groupValues[1].ifEmpty { match.groupValues[2] }.trim()
        if (raw.isEmpty()) return null
        return raw.replace("\\\"", "\"").replace("\\\\", "\\")
    }

    /**
     * Returns a path in [dir] that does not collide with an existing file
     * or partial download. Collisions get " (1)", " (2)", ... before the
     * last extension.
     */
    fun uniqueTarget(dir: File, name: String): File {
        val safe = clean(name) ?: FALLBACK_NAME
        val first = File(dir, safe)
        if (!isTaken(first)) return first
        val dot = safe.lastIndexOf('.')
        val base = if (dot > 0) safe.substring(0, dot) else safe
        val ext = if (dot > 0) safe.substring(dot) else ""
        var index = 1
        while (true) {
            val candidate = File(dir, "$base ($index)$ext")
            if (!isTaken(candidate)) return candidate
            index += 1
        }
    }

    private fun isTaken(file: File): Boolean {
        val dir = file.parentFile
        return file.exists() ||
            File(dir, "${file.name}.pakgrab-part").exists() ||
            File(dir, "${file.name}.pakgrab-part.json").exists()
    }

    private fun clean(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        if (base.isEmpty() || base == "." || base == "..") return null
        var safe = FilenameSanitizer.sanitize(base)
        val dot = safe.indexOf('.')
        val stem = if (dot >= 0) safe.substring(0, dot) else safe
        if (WINDOWS_RESERVED.matches(stem)) safe = "_$safe"
        return safe
    }

    // RFC 5987/6266 value: charset'language'percent-encoded-bytes
    private fun decodeExtended(value: String): String? {
        val first = value.indexOf('\'')
        val second = if (first >= 0) value.indexOf('\'', first + 1) else -1
        if (first < 0 || second < 0) return percentDecode(value, Charsets.UTF_8)
        val charsetName = value.substring(0, first).ifBlank { "UTF-8" }
        val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
        return percentDecode(value.substring(second + 1), charset)
    }

    private fun percentDecode(value: String, charset: Charset): String? = runCatching {
        val bytes = ByteArrayOutputStream()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '%' && i + 2 < value.length) {
                val decoded = value.substring(i + 1, i + 3).toIntOrNull(16)
                if (decoded != null) {
                    bytes.write(decoded)
                    i += 3
                    continue
                }
            }
            if (c.code < 0x80) {
                bytes.write(c.code)
            } else {
                bytes.write(c.toString().toByteArray(charset))
            }
            i += 1
        }
        String(bytes.toByteArray(), charset)
    }.getOrNull()
}
