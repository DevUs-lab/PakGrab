package com.umairdevus.pakgrab.service

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.umairdevus.pakgrab.MainActivity
import com.umairdevus.pakgrab.TestRecords
import com.umairdevus.pakgrab.data.model.DownloadStatus
import com.umairdevus.pakgrab.data.repository.DownloadRepository
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

/**
 * Instrumented pause / resume test (Job 2.8).
 *
 * The download engine is mocked at the queue boundary: WorkManager runs in
 * its test implementation with a no-op executor, so real work is enqueued,
 * observed and cancelled, but no worker body (and no yt-dlp download) ever
 * executes.  Status writes that the worker would perform are applied through
 * the repository, exactly as [com.umairdevus.pakgrab.worker.DownloadWorker]
 * does.
 *
 * MainActivity is kept in the foreground for the whole test so the queue's
 * foreground-service start/stop calls are legal on API 26+.
 */
@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
class PauseResumeTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var queue: DownloadQueue

    @Inject
    lateinit var repository: DownloadRepository

    @Inject
    lateinit var workManager: WorkManager

    private lateinit var activityScenario: ActivityScenario<MainActivity>

    private companion object {
        const val DOWNLOAD_ID = "pause-resume-1"
        const val DOWNLOAD_URL = "https://example.com/videos/pause-resume-1"
        const val AWAIT_TIMEOUT_MS = 15_000L
    }

    @Before
    fun setUp() {
        hiltRule.inject()
        val context: Context = ApplicationProvider.getApplicationContext()
        // Keep the app process in the foreground while the queue starts and
        // stops DownloadService.
        activityScenario = ActivityScenario.launch(
            Intent(context, MainActivity::class.java)
        )
    }

    @After
    fun tearDown() {
        activityScenario.close()
    }

    @Test
    fun pauseMarksRecordPausedAndResumeRestartsDownload() {
        val record = TestRecords.record(
            id = DOWNLOAD_ID,
            url = DOWNLOAD_URL,
            status = DownloadStatus.QUEUED,
        )
        runBlocking { repository.insert(record) }

        // Start the download through the real queue: unique WorkManager work
        // is enqueued and the id becomes active.
        queue.enqueue(record)
        awaitUntil("download becomes active") {
            queue.activeDownloads.value.contains(DOWNLOAD_ID)
        }
        assertTrue(
            "WorkManager should hold unique work for the download",
            workInfoStates().isNotEmpty()
        )

        // Engine boundary: the worker reports the download as started.
        runBlocking {
            repository.updateStatus(DOWNLOAD_ID, DownloadStatus.DOWNLOADING)
            repository.updateProgress(DOWNLOAD_ID, 25, 2_048L, 60L)
        }
        assertEquals(DownloadStatus.DOWNLOADING, persistedStatus())

        // Pause: status becomes PAUSED, the unique work is cancelled and the
        // download leaves the active set.
        queue.pause(DOWNLOAD_ID)
        awaitUntil("download leaves the active set") {
            !queue.activeDownloads.value.contains(DOWNLOAD_ID)
        }
        awaitUntil("unique work is cancelled") {
            workInfoStates().any { it == WorkInfo.State.CANCELLED }
        }
        assertEquals(DownloadStatus.PAUSED, persistedStatus())
        assertFalse(queue.activeDownloads.value.contains(DOWNLOAD_ID))

        // Resume: new unique work is enqueued, the id is active again and the
        // resumed download reports DOWNLOADING from the engine boundary.
        queue.resume(record)
        awaitUntil("resumed download becomes active") {
            queue.activeDownloads.value.contains(DOWNLOAD_ID)
        }
        awaitUntil("resumed work is enqueued") {
            workInfoStates().any { !it.isFinished }
        }

        runBlocking {
            repository.updateStatus(DOWNLOAD_ID, DownloadStatus.DOWNLOADING)
            repository.updateProgress(DOWNLOAD_ID, 60, 4_096L, 30L)
        }

        val resumed = runBlocking { repository.getById(DOWNLOAD_ID) }
        assertEquals(DownloadStatus.DOWNLOADING, resumed?.status)
        assertEquals(60, resumed?.progressPercent)
        assertEquals(4_096L, resumed?.speedBytesPerSec)
        assertEquals(30L, resumed?.etaSeconds)
        assertTrue(queue.activeDownloads.value.contains(DOWNLOAD_ID))
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private fun persistedStatus(): DownloadStatus = runBlocking {
        repository.getById(DOWNLOAD_ID)?.status
            ?: error("Record $DOWNLOAD_ID disappeared from the database")
    }

    private fun workInfoStates(): List<WorkInfo.State> =
        workManager.getWorkInfosForUniqueWork(DOWNLOAD_ID).get()
            .map { it.state }

    private fun awaitUntil(conditionLabel: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + AWAIT_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(50)
        }
        throw AssertionError("Timed out waiting for: $conditionLabel")
    }
}
