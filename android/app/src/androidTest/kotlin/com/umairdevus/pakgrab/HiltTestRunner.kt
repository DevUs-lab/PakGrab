package com.umairdevus.pakgrab

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import dagger.hilt.android.testing.HiltTestApplication

/**
 * Instrumentation runner for the Hilt instrumented tests.
 *
 * Swaps the real [com.umairdevus.pakgrab.PakGrabApplication] for
 * [HiltTestApplication], which lets each test replace production bindings
 * (Room database, WorkManager) through test modules.
 */
class HiltTestRunner : AndroidJUnitRunner() {

    override fun newApplication(
        cl: ClassLoader?,
        name: String?,
        context: Context?
    ): Application = super.newApplication(cl, HiltTestApplication::class.java.name, context)
}
