package com.umairdevus.pakgrab.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests for pure-function helpers in the DownloadBottomSheet layer.
 *
 * [DownloadBottomSheetViewModel] requires Android framework classes
 * (Context via SettingsRepository, WorkManager via DownloadQueue) and
 * cannot be constructed in a plain JVM test.  The ViewModel's coroutine
 * logic is covered by integration / UI tests on a device.
 *
 * These tests cover [friendlyErrorMessage], which has no dependencies.
 */
class DownloadBottomSheetViewModelTest {

    // -------------------------------------------------------------------------
    // friendlyErrorMessage
    // -------------------------------------------------------------------------

    @Test
    fun `returns vpn_block for 403 in message`() {
        assertEquals("vpn_block", friendlyErrorMessage("HTTP Error 403: Forbidden"))
    }

    @Test
    fun `returns vpn_block for blocked keyword`() {
        assertEquals("vpn_block", friendlyErrorMessage("Request was Blocked by server"))
    }

    @Test
    fun `returns vpn_block for geo keyword`() {
        assertEquals("vpn_block", friendlyErrorMessage("GEO restriction applies"))
    }

    @Test
    fun `returns vpn_block for lowercase geo`() {
        assertEquals("vpn_block", friendlyErrorMessage("geo-restricted content"))
    }

    @Test
    fun `returns drm_protected for DRM keyword`() {
        assertEquals("drm_protected", friendlyErrorMessage("DRM content cannot be downloaded"))
    }

    @Test
    fun `returns drm_protected for lowercase drm`() {
        assertEquals("drm_protected", friendlyErrorMessage("drm-protected stream"))
    }

    @Test
    fun `returns drm_protected for encrypted keyword`() {
        assertEquals("drm_protected", friendlyErrorMessage("Stream is encrypted"))
    }

    @Test
    fun `returns raw message for generic network error`() {
        val msg = "Network timeout"
        assertEquals(msg, friendlyErrorMessage(msg))
    }

    @Test
    fun `returns raw message for empty string`() {
        assertEquals("", friendlyErrorMessage(""))
    }

    @Test
    fun `vpn detection is case insensitive for 403`() {
        // 403 is digits, case sensitivity doesn't apply, but verify mixed text works
        assertEquals("vpn_block", friendlyErrorMessage("got a 403 response"))
    }
}
