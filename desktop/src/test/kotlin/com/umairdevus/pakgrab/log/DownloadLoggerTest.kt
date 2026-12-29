package com.umairdevus.pakgrab.log

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadLoggerTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun writesRedactedJsonLinesAndFiltersByDownloadId() {
        val logger = DownloadLogger(temp.newFolder("logs"))
        logger.log("dl-1", "ERROR", "failed https://example.com/v?token=SECRET&id=5")
        logger.log("dl-2", "INFO", "started")
        logger.log("dl-1", "INFO", "resumed")

        val text = logger.logFile.readText()
        assertTrue(text.contains("\"downloadId\":\"dl-1\""))
        assertTrue(text.contains("\"level\":\"ERROR\""))
        assertFalse("Token must never be written to the log", text.contains("SECRET"))
        assertTrue(text.contains("token=REDACTED"))

        val forFirst = logger.readFor("dl-1")
        assertTrue(forFirst.size == 2)
        assertTrue(forFirst.all { it.contains("\"downloadId\":\"dl-1\"") })
        assertTrue(logger.readRecent(1).single().contains("resumed"))
    }

    @Test
    fun neverWritesCookieValuesToLog() {
        val logger = DownloadLogger(temp.newFolder("logs"))
        logger.log("dl-cookie", "ERROR", "Cookie: SID=SECRET_HEADER; HSID=SECOND_SECRET")
        logger.log(
            "dl-cookie",
            "ERROR",
            ".youtube.com\tTRUE\t/\tTRUE\t0\tSID\tSECRET_NETSCAPE\t#HttpOnly_.youtube.com",
        )
        val text = logger.logFile.readText()
        assertFalse(text.contains("SECRET_HEADER"))
        assertFalse(text.contains("SECOND_SECRET"))
        assertFalse(text.contains("SECRET_NETSCAPE"))
        assertTrue(text.contains("REDACTED"))
    }
}
