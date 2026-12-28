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
import com.umairdevus.pakgrab.worker.DownloadWorker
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
 * Status-transition gap (stated explicitly): the PAUSED → DOWNLOADING
 * transition after a resume is written by DownloadWorker.doWork, which the
 * queue-boundary WorkManager mock never runs.  The resume assertions below
 * therefore anchor in queue-observable facts — fresh unfinished unique work
 * and the resume=true flag in the worker's input data, which is the exact
 * contract DownloadWorker reads to call the engine's resume path.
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
        // The shared in-memory database spans every androidTest class in this
        // instrumentation process; start from an empty table.
        runBlocking { TestRecords.clearDatabase(repository) }
        // Keep the network-regained auto-resume path out of the picture: on a
        // connected emulator an onAvailable callback would re-enqueue the
        // paused record mid-test and replace the cancelled unique work chain.
        queue.autoResumeOnConnectivityRegained = false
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
        val originalWork = workInfos().firstOrNull()
            ?: error("WorkManager should hold unique work for the download")

        // Engine boundary: the worker reports the download as started.  This
        // write (status + progress) verifies the repository/DAO path the
        // worker uses; queue.pause below performs its own production writes.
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

        // Resume: fresh unique work (distinct from the cancelled chain) is
        // enqueued and the id is active again.
        queue.resume(record)
        awaitUntil("resumed download becomes active") {
            queue.activeDownloads.value.contains(DOWNLOAD_ID)
        }
        awaitUntil("resumed work is fresh unfinished unique work") {
            workInfos().any { !it.state.isFinished && it.id != originalWork.id }
        }

        // The resumed worker request carries the resume flag and the download
        // identity — exactly the input DownloadWorker reads to call the
        // engine's resume path (KEY_RESUME → engine.resume).  WorkInfo does
        // not expose input data, so the request is asserted through the
        // queue's recorded enqueue contract.
        val resumedInput = queue.lastEnqueuedInputData(DOWNLOAD_ID)
        assertEquals(DOWNLOAD_ID, resumedInput?.getString(DownloadWorker.KEY_DOWNLOAD_ID))
        assertEquals(DOWNLOAD_URL, resumedInput?.getString(DownloadWorker.KEY_URL))
        assertEquals(record.format, resumedInput?.getString(DownloadWorker.KEY_FORMAT_ID))
        assertEquals(true, resumedInput?.getBoolean(DownloadWorker.KEY_RESUME, false))
        assertTrue(queue.activeDownloads.value.contains(DOWNLOAD_ID))

        // Queue-boundary status contract: resume re-enqueues work but leaves
        // the record PAUSED; the PAUSED → DOWNLOADING transition belongs to
        // DownloadWorker.doWork, which this queue-boundary mock never runs
        // (stated gap — nothing here fakes that transition).
        assertEquals(DownloadStatus.PAUSED, persistedStatus())
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private fun persistedStatus(): DownloadStatus = runBlocking {
        repository.getById(DOWNLOAD_ID)?.status
            ?: error("Record $DOWNLOAD_ID disappeared from the database")
    }

    private fun workInfos(): List<WorkInfo> =
        workManager.getWorkInfosForUniqueWork(DOWNLOAD_ID).get()

    private fun workInfoStates(): List<WorkInfo.State> =
        workInfos().map { it.state }

    private fun awaitUntil(conditionLabel: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + AWAIT_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(50)
        }
        throw AssertionError("Timed out waiting for: $conditionLabel")
    }
}
