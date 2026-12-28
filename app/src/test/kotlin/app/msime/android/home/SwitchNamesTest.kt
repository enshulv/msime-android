package app.msime.android.home

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SwitchNamesTest {
    private val application = RuntimeEnvironment.getApplication()

    private fun switches(view: View): List<CompoundButton> = when (view) {
        is CompoundButton -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { switches(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun opened(intent: Intent, type: Class<out Activity>): List<CompoundButton> {
        val page = Robolectric.buildActivity(type, intent).setup().get()
        var waited = 0
        do {
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        } while (switches(page.window.decorView).isEmpty() && waited++ < 200)
        return switches(page.window.decorView)
    }

    private fun opened(type: Class<out Activity>) = opened(Intent(application, type), type)

    private fun unnamed(where: String, found: List<CompoundButton>): List<String> = found.filter {
        it.contentDescription.isNullOrBlank() && it.text.isNullOrBlank()
    }.map { "$where: ${it.javaClass.simpleName}" }

    private fun launchable(name: String) {
        val component = ComponentName(name, "$name.Main")
        val packages = shadowOf(application.packageManager)
        packages.addActivityIfNotPresent(component)
        packages.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        )
    }

    @Test
    fun everySwitchOnASettingsPageHasASpokenName() {
        launchable("org.example.editor")
        SettingsStore(application).raw().edit().putString("sync.backend", "webdav").commit()
        val pages = listOf(
            StatisticsActivity::class.java,
            SyncActivity::class.java,
            DiagnosticLogActivity::class.java,
            VimAppsActivity::class.java
        ).map { it.simpleName to opened(it) }
        val settings = SettingPage.values().flatMap { page -> listOf(page to false, page to true) }
            .map { (page, advanced) ->
                val intent = Intent(application, SettingsActivity::class.java)
                    .putExtra(SettingsActivity.EXTRA_PAGE, page.name)
                    .putExtra(SettingsActivity.EXTRA_ADVANCED, advanced)
                page.name to opened(intent, SettingsActivity::class.java)
            }

        assertTrue(pages.toString(), pages.all { it.second.isNotEmpty() })
        assertEquals(emptyList<String>(), (pages + settings).flatMap { unnamed(it.first, it.second) })
    }
}
