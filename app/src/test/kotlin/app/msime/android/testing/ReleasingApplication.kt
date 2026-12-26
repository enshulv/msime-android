/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.testing

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import app.msime.android.ime.MsimeApplication

object EndOfTest {
    private val releases = ArrayList<() -> Unit>()

    fun release(action: () -> Unit): () -> Unit {
        releases.add(action)
        return { releases.remove(action) }
    }

    fun run() {
        val due = releases.toList()
        releases.clear()
        due.forEach { it() }
    }
}

class ReleasingApplication : MsimeApplication() {
    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                EndOfTest.release { if (!activity.isDestroyed) Instrumentation().callActivityOnDestroy(activity) }
            }

            override fun onActivityStarted(activity: Activity) = Unit

            override fun onActivityResumed(activity: Activity) = Unit

            override fun onActivityPaused(activity: Activity) = Unit

            override fun onActivityStopped(activity: Activity) = Unit

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    override fun onTerminate() {
        EndOfTest.run()
        super.onTerminate()
    }
}
