package app.msime.android.home

import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import app.msime.android.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowInputMethodManager

@Implements(InputMethodManager::class)
class PickerRecorder : ShadowInputMethodManager() {
    @Implementation
    fun showInputMethodPicker() {
        shown++
    }

    companion object {
        var shown = 0
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [PickerRecorder::class])
class SetupButtonsTest {
    private val application = RuntimeEnvironment.getApplication()

    @After
    fun forget() {
        PickerRecorder.shown = 0
    }

    private fun views(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(views(view.getChildAt(i)))
    }

    private fun tap(title: Int): HomeActivity {
        val home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        val wanted = application.getString(title)
        val label = views(home.findViewById(android.R.id.content))
            .filterIsInstance<TextView>()
            .first { it.text.toString() == wanted }
        generateSequence<View>(label) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick()
        return home
    }

    @Test
    fun theEnableRowOpensTheSystemKeyboardSettings() {
        val home = tap(R.string.home_enable)

        assertEquals(Settings.ACTION_INPUT_METHOD_SETTINGS, shadowOf(home).nextStartedActivity?.action)
        assertEquals(0, PickerRecorder.shown)
    }

    @Test
    fun theSelectRowOpensTheSystemKeyboardPicker() {
        tap(R.string.home_select)

        assertEquals(1, PickerRecorder.shown)
    }
}
