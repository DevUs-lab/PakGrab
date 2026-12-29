package com.umairdevus.pakgrab.data.log

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretRedactorTest {

    @Test
    fun redactsCookieHeadersNetscapeLinesAndNamedCookiePairs() {
        val raw = listOf(
            "Cookie: SID=SECRET_COOKIE; HSID=SECOND_SECRET",
            ".youtube.com\tTRUE\t/\tTRUE\t0\tSID\tNETSCAPE_SECRET",
            "#HttpOnly_.youtube.com\tTRUE\t/\tTRUE\t0\tLOGIN_INFO\tHTTPONLY_SECRET",
            "URL https://example.com/v?SID=QUERY_SECRET",
        ).joinToString("\n")
        val redacted = SecretRedactor.redact(raw)
        assertFalse(redacted.contains("SECRET_COOKIE"))
        assertFalse(redacted.contains("SECOND_SECRET"))
        assertFalse(redacted.contains("NETSCAPE_SECRET"))
        assertFalse(redacted.contains("HTTPONLY_SECRET"))
        assertFalse(redacted.contains("QUERY_SECRET"))
        assertTrue(redacted.contains("REDACTED"))
        assertTrue(redacted.contains("https://example.com/v?SID=REDACTED"))
    }

    @Test
    fun leavesNormalLogLinesUntouched() {
        val line = "WARNING: [youtube] HTTP Error 429: Too Many Requests"
        assertTrue(SecretRedactor.redact(line) == line)
    }

    @Test
    fun handlesEmptyText() {
        assertTrue(SecretRedactor.redact("").isEmpty())
    }
}
