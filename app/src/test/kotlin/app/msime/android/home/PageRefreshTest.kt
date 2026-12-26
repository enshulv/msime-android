package app.msime.android.home

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ScrollView
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsActivity
import app.msime.android.theme.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PageRefreshTest {
    private val application: Application get() = RuntimeEnvironment.getApplication()

    private var destroyed = 0

    private companion object {
        const val SCROLLED = 60
    }

    private fun countDestroys() = application.registerActivityLifecycleCallbacks(object :
        Application.ActivityLifecycleCallbacks {
        override fun onActivityDestroyed(activity: Activity) {
            destroyed++
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    })

    private fun <T : Activity> returnAfter(type: Class<T>, intent: Intent?, change: () -> Unit) {
        val controller = Robolectric.buildActivity(type, intent).setup()
        idle()
        countDestroys()
        controller.pause().stop()
        change()
        controller.restart().start().resume()
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun chooseDark() {
        ThemeManager.prefs(application).edit()
            .putString(SettingKeys.AppearanceThemeMode.STORAGE, "dark")
            .commit()
    }

    private fun settingsPage() = Intent(application, SettingsActivity::class.java)
        .putExtra(SettingsActivity.EXTRA_PAGE, "CANDIDATES")

    @Test
    fun theAppHomeIsRebuiltWhenReturnedToAfterTheThemeChanged() {
        returnAfter(HomeActivity::class.java, null, ::chooseDark)

        assertEquals(1, destroyed)
    }

    @Test
    fun aSettingsPageIsRebuiltWhenReturnedToAfterTheThemeChanged() {
        returnAfter(SettingsActivity::class.java, settingsPage(), ::chooseDark)

        assertEquals(1, destroyed)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h240dp-mdpi")
    fun theRebuiltSettingsHomeKeepsTheSearchTextAndThePlaceScrolledTo() {
        val pages = mutableListOf<Activity>()
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        idle()
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                pages.add(activity)
            }

            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        })
        searchField(controller.get()).setText("词")
        idle()
        scroll(controller.get()).scrollTo(0, SCROLLED)
        assertEquals(SCROLLED, scroll(controller.get()).scrollY)

        controller.pause().stop()
        chooseDark()
        controller.restart()
        idle()

        val rebuilt = pages.single()
        assertEquals("词", searchField(rebuilt).text.toString())
        assertEquals(SCROLLED, scroll(rebuilt).scrollY)
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun searchField(page: Activity) = descendants(page.window.decorView).filterIsInstance<EditText>().first()

    private fun scroll(page: Activity) = descendants(page.window.decorView).filterIsInstance<ScrollView>().first()

    @Test
    fun pagesReturnedToWithNothingChangedStayAsTheyAre() {
        returnAfter(HomeActivity::class.java, null) {}
        returnAfter(SettingsActivity::class.java, settingsPage()) {}

        assertEquals(0, destroyed)
    }
}
