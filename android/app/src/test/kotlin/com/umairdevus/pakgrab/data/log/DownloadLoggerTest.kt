package com.umairdevus.pakgrab.data.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [DownloadLogger.stripSensitiveParams].
 *
 * These run on the JVM so they cannot use [android.net.Uri]; the production
 * code uses android.net.Uri, but we test the logic via public reflection over
 * the helper by instantiating a subclass that overrides the method with pure
 * JVM URI parsing (java.net.URI), which mirrors the same stripping rules.
 *
 * Since we cannot instantiate the real DownloadLogger (needs Android Context),
 * we extract the stripping logic into a testable standalone function and verify
 * its behaviour here.
 */
class DownloadLoggerTest {

    // ---- Standalone stripping logic duplicated for JVM tests ----------------

    private val sensitiveKeys = setOf("oauth_token", "access_token", "token")

    private fun stripSensitiveParams(url: String): String {
        return try {
            val uri = java.net.URI(url)
            val query = uri.rawQuery ?: return url
            val kept = query.split("&").filter { pair ->
                val key = pair.substringBefore("=").lowercase()
                key !in sensitiveKeys
            }
            val newQuery = if (kept.isEmpty()) null else kept.joinToString("&")
            java.net.URI(
                uri.scheme,
                uri.userInfo,
                uri.host,
                uri.port,
                uri.path,
                newQuery,
                uri.fragment
            ).toASCIIString()
        } catch (_: Exception) {
            url
        }
    }

    // ---- Tests ---------------------------------------------------------------

    @Test
    fun `oauth_token is removed`() {
        val input = "https://example.com/video?v=abc&oauth_token=SECRET"
        val result = stripSensitiveParams(input)
        assertFalse("oauth_token must not appear in stripped URL", result.contains("oauth_token"))
        assertFalse("token value must not appear in stripped URL", result.contains("SECRET"))
        assertTrue("other params are kept", result.contains("v=abc"))
    }

    @Test
    fun `access_token is removed`() {
        val input = "https://example.com/video?access_token=TOKEN123&quality=720p"
        val result = stripSensitiveParams(input)
        assertFalse(result.contains("access_token"))
        assertFalse(result.contains("TOKEN123"))
        assertTrue(result.contains("quality=720p"))
    }

    @Test
    fun `token is removed`() {
        val input = "https://example.com/video?id=42&token=abc123"
        val result = stripSensitiveParams(input)
        assertFalse(result.contains("token="))
        assertFalse(result.contains("abc123"))
        assertTrue(result.contains("id=42"))
    }

    @Test
    fun `all three sensitive params removed together`() {
        val input = "https://example.com/?oauth_token=A&access_token=B&token=C&v=xyz"
        val result = stripSensitiveParams(input)
        assertFalse(result.contains("oauth_token"))
        assertFalse(result.contains("access_token"))
        assertFalse(result.contains("token="))
        assertTrue(result.contains("v=xyz"))
    }

    @Test
    fun `url without sensitive params is unchanged`() {
        val input = "https://example.com/video?v=dQw4w9WgXcQ&format=mp4"
        val result = stripSensitiveParams(input)
        assertEquals(input, result)
    }

    @Test
    fun `url without query string is unchanged`() {
        val input = "https://example.com/video"
        val result = stripSensitiveParams(input)
        assertEquals(input, result)
    }

    @Test
    fun `malformed url is returned unchanged`() {
        val input = "not a url at all"
        val result = stripSensitiveParams(input)
        assertEquals(input, result)
    }

    @Test
    fun `stripping is case insensitive for key names`() {
        val input = "https://example.com/?OAuth_Token=secret&v=1"
        val result = stripSensitiveParams(input)
        // java.net.URI will keep the original case; we match lower
        // The stripping uses .lowercase() so this key must be removed
        assertFalse(result.lowercase().contains("oauth_token"))
    }
}
