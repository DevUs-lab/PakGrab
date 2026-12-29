package com.umairdevus.pakgrab.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.umairdevus.pakgrab.TestRecords
import com.umairdevus.pakgrab.data.model.DownloadStatus
import com.umairdevus.pakgrab.data.repository.DownloadRepository
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

/**
 * Instrumented Room tests (Job 2.8) running against an in-memory database
 * injected by [com.umairdevus.pakgrab.di.TestDatabaseModule].
 *
 * Every search goes through the DAO's parameterized LIKE query (the search
 * term is a bound argument, never concatenated into SQL).
 */
@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
class DatabaseTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var repository: DownloadRepository

    @Before
    fun setUp() {
        hiltRule.inject()
        // The in-memory test database is a process-wide Singleton shared with
        // the other androidTest classes; start this class from empty rows.
        runBlocking { TestRecords.clearDatabase(repository) }
    }

    // ------------------------------------------------------------------
    // Insert / read
    // ------------------------------------------------------------------

    @Test
    fun insertPersistsEveryColumn() = runBlocking {
        val record = TestRecords.record(
            id = "db-insert",
            url = "https://example.com/videos/db-insert",
            title = "Insert round trip",
            filePath = "/downloads/db-insert.mp4",
            createdAt = 1_700_000_000_000L,
        )

        repository.insert(record)

        val loaded = repository.getById("db-insert")
        assertEquals(record, loaded)
    }

    @Test
    fun insertWithSameIdReplacesRow() = runBlocking {
        repository.insert(TestRecords.record(
            id = "db-replace",
            url = "https://example.com/videos/db-replace-original",
        ))
        repository.insert(TestRecords.record(
            id = "db-replace",
            url = "https://example.com/videos/db-replace-new",
            title = "Replaced row",
        ))

        val loaded = repository.getById("db-replace")
        assertEquals("Replaced row", loaded?.title)
        assertEquals("https://example.com/videos/db-replace-new", loaded?.url)
        assertEquals(1, repository.getAll().first().count { it.id == "db-replace" })
    }

    // ------------------------------------------------------------------
    // Parameterized search
    // ------------------------------------------------------------------

    @Test
    fun searchByTitleReturnsOnlyMatchingRows() = runBlocking {
        repository.insert(TestRecords.record(
            id = "db-search-cat",
            url = "https://example.com/videos/cat",
            title = "Alpha feline recording",
            createdAt = 1_700_000_000_001L,
        ))
        repository.insert(TestRecords.record(
            id = "db-search-dog",
            url = "https://example.com/videos/dog",
            title = "Beta canine recording",
            createdAt = 1_700_000_000_002L,
        ))
        repository.insert(TestRecords.record(
            id = "db-search-bird",
            url = "https://example.com/videos/bird",
            title = "Gamma avian recording",
            createdAt = 1_700_000_000_003L,
        ))

        val feline = repository.search("feline").first()
        assertEquals(listOf("db-search-cat"), feline.map { it.id })

        // search() orders by createdAt DESC, so newest insert comes first.
        val recordings = repository.search("recording").first()
        assertEquals(
            listOf("db-search-bird", "db-search-dog", "db-search-cat"),
            recordings.map { it.id }
        )
    }

    @Test
    fun searchMatchesRowsContainingTheTermInsideTheTitle() = runBlocking {
        repository.insert(TestRecords.record(
            id = "db-search-partial",
            url = "https://example.com/videos/partial",
            title = "Gala felt-tip marker",
        ))

        // '%a fel%' must match "Gala felt-tip marker" through the parameterized
        // LIKE query — the term is a bound argument, never SQL text.  The title
        // deliberately avoids the terms used by the other search tests so this
        // class's exact-list assertions stay order-independent.
        val partial = repository.search("a fel").first()
        assertEquals(listOf("db-search-partial"), partial.map { it.id })
    }

    @Test
    fun searchByUrlReturnsOnlyMatchingRows() = runBlocking {
        repository.insert(TestRecords.record(
            id = "db-search-url",
            url = "https://cdn.example.org/stream/episode-9",
            title = "Episode 9",
        ))
        repository.insert(TestRecords.record(
            id = "db-search-other",
            url = "https://example.com/videos/other",
            title = "Other clip",
        ))

        val byUrlPath = repository.search("cdn.example.org/stream").first()
        assertEquals(listOf("db-search-url"), byUrlPath.map { it.id })

        val byIdFragment = repository.search("episode-9").first()
        assertEquals(listOf("db-search-url"), byIdFragment.map { it.id })
    }

    @Test
    fun searchWithoutMatchesReturnsEmptyList() = runBlocking {
        repository.insert(TestRecords.record(
            id = "db-search-none",
            url = "https://example.com/videos/none",
            title = "Quiet yawning probe",
        ))

        assertTrue(repository.search("zebra").first().isEmpty())
    }

    // ------------------------------------------------------------------
    // Status updates
    // ------------------------------------------------------------------

    @Test
    fun updateStatusChangesOnlyTheTargetRow() = runBlocking {
        repository.insert(TestRecords.record(
            id = "db-status-target",
            url = "https://example.com/videos/status-target",
        ))
        repository.insert(TestRecords.record(
            id = "db-status-other",
            url = "https://example.com/videos/status-other",
        ))

        repository.updateStatus("db-status-target", DownloadStatus.DOWNLOADING)
        repository.updateStatus("db-status-target", DownloadStatus.PAUSED)

        assertEquals(DownloadStatus.PAUSED, repository.getById("db-status-target")?.status)
        assertEquals(DownloadStatus.QUEUED, repository.getById("db-status-other")?.status)
    }

    @Test
    fun updateProgressPersistsProgressFields() = runBlocking {
        repository.insert(TestRecords.record(
            id = "db-progress",
            url = "https://example.com/videos/progress",
        ))

        repository.updateProgress(
            id = "db-progress",
            progressPercent = 42,
            speedBytesPerSec = 1_048_576L,
            etaSeconds = 97L,
        )

        val loaded = repository.getById("db-progress")
        assertEquals(42, loaded?.progressPercent)
        assertEquals(1_048_576L, loaded?.speedBytesPerSec)
        assertEquals(97L, loaded?.etaSeconds)
    }

    // ------------------------------------------------------------------
    // Delete
    // ------------------------------------------------------------------

    @Test
    fun deleteRemovesOnlyTheTargetRow() = runBlocking {
        repository.insert(TestRecords.record(
            id = "db-delete-target",
            url = "https://example.com/videos/delete-target",
        ))
        repository.insert(TestRecords.record(
            id = "db-delete-keeper",
            url = "https://example.com/videos/delete-keeper",
        ))

        repository.delete(TestRecords.record(
            id = "db-delete-target",
            url = "https://example.com/videos/delete-target",
        ))

        assertNull(repository.getById("db-delete-target"))
        assertEquals(DownloadStatus.QUEUED, repository.getById("db-delete-keeper")?.status)
    }
}
