/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.os.Looper
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.core.MsimeInputService
import app.msime.android.data.diagnostics.diagnosticLog
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.ByteArrayOutputStream
import java.util.Collections
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ServiceTeardownTest {
    private val escaped = Collections.synchronizedList(mutableListOf<String>())
    private val previous = Thread.getDefaultUncaughtExceptionHandler()

    @After
    fun restore() = Thread.setDefaultUncaughtExceptionHandler(previous)

    @Test
    fun destroyedAfterTheDictionariesLoadedButBeforeTheCallbackRan() {
        val (service, loader) = createWhileLoadingIsHeld {}
        loader.join()
        val registered = features(service)
        val engine = service.engineOrNull as MsimeEngine
        service.onDestroy()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(emptyList<String>(), escaped)
        assertEquals(registered, features(service))
        assertNull(service.engineOrNull)
        assertEquals(0L, handle(engine))
    }

    @Test
    fun destroyedWhileTheDictionariesAreStillLoading() {
        lateinit var engine: MsimeEngine
        var registered = emptyList<String>()
        val (service, loader) = createWhileLoadingIsHeld { service ->
            engine = service.engineOrNull as MsimeEngine
            registered = features(service)
            service.onDestroy()
        }
        loader.join()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(emptyList<String>(), escaped)
        assertFalse("dictionary_failed" in logged())
        assertEquals(registered, features(service))
        assertNull(service.engineOrNull)
        assertEquals(0L, handle(engine))
    }

    private fun logged(): String {
        val written = ByteArrayOutputStream()
        diagnosticLog(RuntimeEnvironment.getApplication()).export(written)
        return written.toString("UTF-8")
    }

    private fun createWhileLoadingIsHeld(whileHeld: (MsimeInputService) -> Unit): Pair<MsimeInputService, Thread> {
        Thread.setDefaultUncaughtExceptionHandler { _, error -> escaped.add(error.message.orEmpty()) }
        val earlier = loaders()
        SettingsStore(RuntimeEnvironment.getApplication()).setBool(SettingKeys.GeneralDiagnosticLog.STORAGE, true)
        synchronized(AssetInstaller) {
            val service = Robolectric.buildService(MsimeInputService::class.java).create().get()
            val loader = (loaders() - earlier).single()
            var waited = 0
            while (loader.state != Thread.State.BLOCKED) {
                check(waited++ < 600) { "the loader never reached the dictionaries" }
                Thread.sleep(10)
            }
            whileHeld(service)
            return service to loader
        }
    }

    private fun loaders() = Thread.getAllStackTraces().keys.filter { it.name == "msime-init" }.toSet()

    private fun features(service: MsimeInputService): List<String> =
        (member(service.featureRegistry, "features") as List<*>).map { it!!.javaClass.simpleName }

    private fun handle(engine: MsimeEngine) = member(member(engine, "owned")!!, "value")

    private fun member(owner: Any, name: String): Any? =
        owner.javaClass.getDeclaredField(name).also { it.isAccessible = true }.get(owner)
}
