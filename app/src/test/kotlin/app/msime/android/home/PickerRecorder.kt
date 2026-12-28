package app.msime.android.home

import android.view.inputmethod.InputMethodManager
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
