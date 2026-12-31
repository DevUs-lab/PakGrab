package com.umairdevus.pakgrab.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DirectFileNameTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun resolvesPriorityContentDispositionThenSuggestedThenUrl() {
        val url = "https://example.com/files/from-url.zip"
        assertEquals(
            "from-header.bin",
            DirectFileName.resolve("attachment; filename=\"from-header.bin\"", url, "suggested.zip"),
        )
        assertEquals(
            "suggested.zip",
            DirectFileName.resolve(null, url, "suggested.zip"),
        )
        assertEquals(
            "from-url.zip",
            DirectFileName.resolve("", url, "  "),
        )
        assertEquals(
            DirectFileName.FALLBACK_NAME,
            DirectFileName.resolve(null, "https://example.com/", null),
        )
    }

    @Test
    fun parsesPlainAndExtendedContentDisposition() {
        assertEquals(
            "a b.txt",
            DirectFileName.filenameFromContentDisposition("attachment; filename=\"a b.txt\""),
        )
        assertEquals(
            "a;b.txt",
            DirectFileName.filenameFromContentDisposition("attachment; filename=\"a;b.txt\"; size=12"),
        )
        assertEquals(
            "plain.bin",
            DirectFileName.filenameFromContentDisposition("attachment; filename=plain.bin"),
        )
        assertEquals(
            "\u2713 report (1).pdf",
            DirectFileName.filenameFromContentDisposition(
                "attachment; filename*=UTF-8''%E2%9C%93%20report%20(1).pdf",
            ),
        )
        assertEquals(
            "caf\u00E9.txt",
            DirectFileName.filenameFromContentDisposition("attachment; filename*=ISO-8859-1''caf%E9.txt"),
        )
        assertEquals(
            "utf8 name.txt",
            DirectFileName.filenameFromContentDisposition("attachment; filename*=UTF-8''utf8%20name.txt"),
        )
        assertNull(DirectFileName.filenameFromContentDisposition(null))
        assertNull(DirectFileName.filenameFromContentDisposition("attachment"))
        assertNull(DirectFileName.filenameFromContentDisposition("attachment; filename="))
    }

    @Test
    fun stripsPathsSanitizesAndHandlesReservedNames() {
        assertEquals(
            "x.txt",
            DirectFileName.resolve("attachment; filename=\"../../evil/x.txt\"", "https://example.com/a.zip"),
        )
        assertEquals(
            "y.txt",
            DirectFileName.resolve("attachment; filename=\"C:\\evil\\y.txt\"", "https://example.com/a.zip"),
        )
        assertEquals(
            "bad_name_.txt",
            DirectFileName.resolve("attachment; filename=\"bad:name?.txt\"", "https://example.com/a.zip"),
        )
        assertEquals(
            "safe.bin",
            DirectFileName.resolve(null, "https://example.com/a.zip", "some/dir\\safe.bin"),
        )
        assertEquals(
            "_CON.txt",
            DirectFileName.resolve(null, "https://example.com/CON.txt"),
        )
        assertEquals(
            "_nul",
            DirectFileName.resolve(null, "https://example.com/nul"),
        )
        assertEquals(
            "my _name_.txt",
            DirectFileName.resolve("attachment; filename=\"my \\\"name\\\".txt\"", "https://example.com/a.zip"),
        )
    }

    @Test
    fun uniqueTargetAvoidsFilesPartsAndMetadata() {
        val dir = temp.newFolder("out")
        assertEquals(File(dir, "file.zip"), DirectFileName.uniqueTarget(dir, "file.zip"))

        File(dir, "file.zip").writeText("old")
        assertEquals(File(dir, "file (1).zip"), DirectFileName.uniqueTarget(dir, "file.zip"))

        File(dir, "file (1).zip").writeText("old")
        assertEquals(File(dir, "file (2).zip"), DirectFileName.uniqueTarget(dir, "file.zip"))

        File(dir, "data.zip.pakgrab-part").writeText("partial")
        assertEquals(File(dir, "data (1).zip"), DirectFileName.uniqueTarget(dir, "data.zip"))

        File(dir, "meta.zip.pakgrab-part.json").writeText("{}")
        assertEquals(File(dir, "meta (1).zip"), DirectFileName.uniqueTarget(dir, "meta.zip"))

        File(dir, "README").writeText("old")
        assertEquals(File(dir, "README (1)"), DirectFileName.uniqueTarget(dir, "README"))
    }
}
