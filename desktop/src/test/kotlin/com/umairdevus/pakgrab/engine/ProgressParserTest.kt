package com.umairdevus.pakgrab.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProgressParserTest {

    @Test
    fun parsesPercentSpeedAndEta() {
        val parsed = ProgressParser.parse("[download]  42.3% of  10.00MiB at  1.50MiB/s ETA 00:12")
        val progress = parsed.progress
        assertNotNull(progress)
        assertEquals(42.3, progress!!.percent!!, 0.001)
        assertEquals((1.5 * 1024 * 1024).toLong(), progress.speedBytesPerSec)
        assertEquals(12L, progress.etaSeconds)
    }

    @Test
    fun parsesLongEtaAndUnknownSpeed() {
        val parsed = ProgressParser.parse("[download] 100% of  1.00GiB at  Unknown B/s ETA 01:02:03")
        assertEquals(100.0, parsed.progress!!.percent!!, 0.001)
        assertNull(parsed.progress!!.speedBytesPerSec)
        assertEquals(3723L, parsed.progress!!.etaSeconds)
    }

    @Test
    fun parsesDestinationMergerAndFinalFileMarker() {
        assertEquals(
            "/videos/My Video [id].mp4",
            ProgressParser.parse("[download] Destination: /videos/My Video [id].mp4").destination,
        )
        assertEquals(
            "/videos/final.mp4",
            ProgressParser.parse("[Merger] Merging formats into \"/videos/final.mp4\"").destination,
        )
        assertEquals(
            "/videos/final.mp4",
            ProgressParser.parse("${YtDlpArguments.FILE_MARKER}/videos/final.mp4").finalPath,
        )
    }

    @Test
    fun ignoresUnrelatedLines() {
        val parsed = ProgressParser.parse("[youtube] Extracting URL: https://example.com/v")
        assertNull(parsed.progress)
        assertNull(parsed.destination)
        assertNull(parsed.finalPath)
    }
}
