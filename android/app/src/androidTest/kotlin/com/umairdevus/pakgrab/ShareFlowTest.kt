package com.umairdevus.pakgrab

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.umairdevus.pakgrab.ShareIntentHandler.ShareResult
import com.umairdevus.pakgrab.data.model.DownloadRecord
import com.umairdevus.pakgrab.data.model.DownloadStatus
import com.umairdevus.pakgrab.data.repository.DownloadRepository
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

/**
 * Instrumented tests for the Android share flow (Job 2.8).
 *
 * A shared link arrives as an ACTION_SEND / text/plain intent.  The decision
 * of which UI path to take (bottom sheet vs. toast-and-finish) is made by
 * [ShareIntentHandler]; where a device UI assertion would be impractical,
 * these tests assert on that handler's decision, exactly as [ShareActivity]
 * consumes it.
 *
 * The bottom sheet itself fetches video info over the network with yt-dlp,
 * so a full end-to-end share → sheet → download run needs a real device with
 * connectivity; nothing here fakes that result.  The sheet's compose path is
 * nevertheless instrumented: [sheetComposeRule] launches ShareActivity with a
 * valid shared URL (the ACTION_SEND intent a real share produces), and the
 * sheet is asserted by its test tag in whichever state the info fetch leaves
 * it — loading skeleton, loaded content or error content — so the assertion
 * fails open to network conditions, never fakes success.
 */
@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
class ShareFlowTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    /**
     * Compose assertions for [shareActivityWithValidUrlComposesTheBottomSheet],
     * which launches [ShareActivity] itself. Launching the sheet in a
     * class-wide rule would start a metadata fetch and leave a live
     * [ShareActivity] behind for every unrelated test in this class.
     */
    @get:Rule(order = 1)
    val sheetComposeRule = createEmptyComposeRule()

    @Inject
    lateinit var repository: DownloadRepository

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private companion object {
        const val SHARED_URL = "https://www.youtube.com/watch?v=shareflow1"
        const val DOWNLOADING_URL = "https://www.youtube.com/watch?v=shareflow2"
        const val PAUSED_URL = "https://www.youtube.com/watch?v=shareflow3"
        const val COMPLETED_URL = "https://www.youtube.com/watch?v=shareflow4"
        const val SHEET_URL = "https://example.com/videos/share-sheet-compose"
        const val ACTIVITY_ACTIVE_URL = "https://example.com/videos/share-activity-active"
        val ACTIVE_STATUSES = setOf(
            DownloadStatus.QUEUED,
            DownloadStatus.DOWNLOADING,
            DownloadStatus.PAUSED,
        )
    }

    @Before
    fun setUp() {
        hiltRule.inject()
        // The in-memory test database is a process-wide Singleton shared with
        // the other androidTest classes; start this class from empty rows.
        runBlocking { TestRecords.clearDatabase(repository) }
    }

    // ------------------------------------------------------------------
    // ACTION_SEND intent → bottom sheet path
    // ------------------------------------------------------------------

    @Test
    fun shareIntentWithValidUrlChoosesBottomSheetPath() {
        val intent = shareIntent(SHARED_URL)

        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("text/plain", intent.type)

        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        val result = ShareIntentHandler.handle(sharedText) { null }

        assertEquals(ShareResult.Valid(SHARED_URL), result)
    }

    @Test
    fun shareIntentWithoutExtraTextChoosesNullUrlPath() {
        val intent = shareIntent(extraText = null)

        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        val result = ShareIntentHandler.handle(sharedText) { null }

        assertEquals(ShareResult.NullUrl, result)
    }

    @Test
    fun shareIntentWithPlainTextChoosesNotAUrlPath() {
        val intent = shareIntent("check out this cool video")

        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        val result = ShareIntentHandler.handle(sharedText) { null }

        assertEquals(ShareResult.NotAUrl, result)
    }

    // ------------------------------------------------------------------
    // ACTION_SEND intent vs. live database state
    // ------------------------------------------------------------------

    @Test
    fun shareIntentForDownloadingUrlChoosesAlreadyDownloadingPath() {
        insert(TestRecords.record(
            id = "share-downloading",
            url = DOWNLOADING_URL,
            status = DownloadStatus.DOWNLOADING,
        ))

        val intent = shareIntent(DOWNLOADING_URL)
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        val result = ShareIntentHandler.handle(sharedText, ::activeStatusFromDatabase)

        assertEquals(ShareResult.AlreadyDownloading(DownloadStatus.DOWNLOADING), result)
    }

    @Test
    fun shareIntentForPausedUrlChoosesAlreadyDownloadingPath() {
        insert(TestRecords.record(
            id = "share-paused",
            url = PAUSED_URL,
            status = DownloadStatus.PAUSED,
        ))

        val intent = shareIntent(PAUSED_URL)
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        val result = ShareIntentHandler.handle(sharedText, ::activeStatusFromDatabase)

        assertEquals(ShareResult.AlreadyDownloading(DownloadStatus.PAUSED), result)
    }

    @Test
    fun shareIntentForCompletedUrlStillChoosesBottomSheetPath() {
        insert(TestRecords.record(
            id = "share-completed",
            url = COMPLETED_URL,
            status = DownloadStatus.COMPLETED,
        ))

        val intent = shareIntent(COMPLETED_URL)
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        val result = ShareIntentHandler.handle(sharedText, ::activeStatusFromDatabase)

        assertEquals(ShareResult.Valid(COMPLETED_URL), result)
    }

    // ------------------------------------------------------------------
    // Device-side share menu registration
    // ------------------------------------------------------------------

    @Test
    fun pakGrabIsRegisteredAsAShareTargetForPlainText() {
        val shareTarget = Intent(Intent.ACTION_SEND).apply { type = "text/plain" }

        val resolvesToUs = context.packageManager
            .queryIntentActivities(shareTarget, 0)
            .any { info ->
                info.activityInfo.packageName == context.packageName &&
                        info.activityInfo.name == ShareActivity::class.java.name
            }

        assertTrue(
            "ShareActivity should resolve as an ACTION_SEND/text/plain target",
            resolvesToUs
        )
    }

    @Test
    fun shareActivityFinishesItselfForNonUrlShareText() {
        val activity = launchAndWaitForDestroyed("not a url at all")

        assertTrue(
            "ShareActivity must finish itself for text that is not a URL",
            activity.isFinishing
        )
    }

    @Test
    fun shareActivityWithValidUrlComposesTheBottomSheet() {
        // Launch ShareActivity with an ACTION_SEND intent carrying a valid
        // URL so the activity takes the Valid branch.  The sheet must be
        // composed in some state; which one depends on the metadata fetch,
        // so only existence of the sheet content node is asserted here.
        val scenario: ActivityScenario<ShareActivity> =
            ActivityScenario.launch(shareActivityIntent(SHEET_URL))
        try {
            sheetComposeRule.waitForIdle()
            sheetComposeRule.onNodeWithTag("download_sheet_content").assertExists()
        } finally {
            scenario.close()
        }
    }

    @Test
    fun shareActivityForAlreadyActiveUrlToastsAndFinishesItself() {
        insert(TestRecords.record(
            id = "share-activity-active",
            url = ACTIVITY_ACTIVE_URL,
            status = DownloadStatus.DOWNLOADING,
        ))

        val activity = launchAndWaitForDestroyed(ACTIVITY_ACTIVE_URL)

        assertTrue(
            "ShareActivity must finish itself when the shared URL is already downloading",
            activity.isFinishing
        )
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private fun shareIntent(extraText: String?): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            extraText?.let { putExtra(Intent.EXTRA_TEXT, it) }
        }

    private fun shareActivityIntent(extraText: String): Intent =
        Intent(context, ShareActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, extraText)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /**
     * Launches [ShareActivity] with a shared URL and waits for it to be
     * destroyed. Both [ActivityScenario] and Instrumentation.startActivitySync
     * wait for RESUME, which never arrives when ShareActivity finishes itself
     * in onCreate, so start it directly and observe its lifecycle instead.
     */
    private fun launchAndWaitForDestroyed(extraText: String): Activity {
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        val activityRef = AtomicReference<Activity?>()
        val destroyed = CountDownLatch(1)
        val callback = ActivityLifecycleCallback { activity, stage ->
            if (activity is ShareActivity) {
                if (stage == Stage.CREATED) activityRef.set(activity)
                if (stage == Stage.DESTROYED) {
                    activityRef.compareAndSet(null, activity)
                    destroyed.countDown()
                }
            }
        }
        monitor.addLifecycleCallback(callback)
        try {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.runOnMainSync {
                context.startActivity(shareActivityIntent(extraText))
            }
            assertTrue(
                "ShareActivity should finish and be destroyed",
                destroyed.await(10, TimeUnit.SECONDS),
            )
            return requireNotNull(activityRef.get())
        } finally {
            monitor.removeLifecycleCallback(callback)
        }
    }

    /**
     * Mirrors [ShareActivity]'s active-status lookup: the first record whose
     * URL matches the shared link and whose status is QUEUED / DOWNLOADING /
     * PAUSED, or null when the link is free to download again.
     */
    private fun activeStatusFromDatabase(url: String): DownloadStatus? = runBlocking {
        repository.getAll().first()
            .firstOrNull { record -> record.url == url && record.status in ACTIVE_STATUSES }
            ?.status
    }

    private fun insert(record: DownloadRecord) {
        runBlocking { repository.insert(record) }
    }
}
