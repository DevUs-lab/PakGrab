package com.umairdevus.pakgrab.runtime

import com.umairdevus.pakgrab.data.AppPaths
import com.umairdevus.pakgrab.model.DownloadMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RuntimeWiringTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun createsStoresStartsAndStopsBridgeAndRejectsInvalidUrl() {
        val paths = AppPaths(temp.newFolder("app-data"))
        val runtime = AppRuntime.create(paths)
        try {
            assertTrue(runtime.settings.value.notificationsEnabled)
            assertTrue(File(paths.root, "bridge.json").exists())

            val invalid = runtime.submitUrl("file:///etc/passwd", DownloadMode.MP4)
            assertTrue(invalid.isFailure)
            assertTrue(runtime.records.value.isEmpty())

            runtime.settingsStore.update { it.copy(concurrentDownloads = 99) }
            assertTrue(runtime.settings.value.concurrentDownloads == 5)
            assertTrue(File(paths.root, "settings.json").exists())
        } finally {
            runtime.close()
        }
        assertFalse(File(paths.root, "bridge.json").exists())
    }
}
