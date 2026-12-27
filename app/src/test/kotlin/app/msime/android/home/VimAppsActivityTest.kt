/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ResolveInfo
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.data.AppModeRepository
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.permit
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowApplicationPackageManager

@Implements(className = "android.app.ApplicationPackageManager")
class SlowPackageManager : ShadowApplicationPackageManager() {
    @Implementation
    override fun queryIntentActivities(intent: Intent, flags: Int): List<ResolveInfo> {
        try {
            gate.await(10, TimeUnit.SECONDS)
        } catch (stopped: InterruptedException) {
            interrupted.countDown()
            throw stopped
        }
        return super.queryIntentActivities(intent, flags)
    }

    companion object {
        var gate = CountDownLatch(1)
        var interrupted = CountDownLatch(1)

        fun hold() {
            gate = CountDownLatch(1)
            interrupted = CountDownLatch(1)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
class VimAppsActivityTest {
    private val application get() = RuntimeEnvironment.getApplication()

    private fun launchable(app: String) {
        val component = ComponentName(app, "$app.Main")
        val packages = shadowOf(application.packageManager)
        packages.addActivityIfNotPresent(component)
        packages.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        )
    }

    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun open() = Robolectric.buildActivity(VimAppsActivity::class.java).setup()

    private fun awaitText(view: View, text: String): List<String> {
        var waited = 0
        while (text !in texts(view) && waited++ < 500) {
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
        return texts(view)
    }

    @Test
    fun theApplicationsOfTheHomeScreenAreOfferedAndRememberedOnesAreNot() {
        launchable("org.example.editor")
        AppModeRepository.of(application).remember(permit, "org.example.visited", true)
        val texts = awaitText(open().get().window.decorView, "org.example.editor")
        assertTrue(texts.toString(), "org.example.editor" in texts)
        assertFalse(texts.toString(), "org.example.visited" in texts)
    }

    @Test
    @Config(shadows = [SlowPackageManager::class])
    fun theChosenApplicationsShowWithoutWaitingForTheSlowListOfInstalledOnes() {
        SlowPackageManager.hold()
        launchable("org.example.editor")
        VimAppList(SettingsStore(application)).set("org.example.chosen", true)
        val page = open().get().window.decorView
        val early = texts(page)
        assertTrue(early.toString(), "org.example.chosen" in early)
        assertFalse(early.toString(), "org.example.editor" in early)
        SlowPackageManager.gate.countDown()
        val late = awaitText(page, "org.example.editor")
        assertTrue(late.toString(), "org.example.editor" in late)
    }

    @Test
    @Config(shadows = [SlowPackageManager::class])
    fun leavingThePageCancelsTheListStillBeingRead() {
        SlowPackageManager.hold()
        open().pause().stop().destroy()
        assertTrue(SlowPackageManager.interrupted.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun onlyTheHomeScreenApplicationsAreDeclaredAsVisible() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue("<queries>" in manifest)
        val queries = manifest.substringAfter("<queries>").substringBefore("</queries>")
        assertTrue(queries, "android.intent.category.LAUNCHER" in queries)
        assertFalse("QUERY_ALL_PACKAGES" in manifest)
    }
}
