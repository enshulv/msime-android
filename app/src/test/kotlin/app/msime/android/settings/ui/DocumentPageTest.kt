package app.msime.android.settings.ui

import android.view.ContextThemeWrapper
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DocumentPageTest {
    @Test
    fun theLicencePageDoesNotShowTheMarkupCommentsOfTheNoticeFiles() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)
        val page = LinearLayout(context)
        DocumentPage.build(context, page, DocumentPage.LICENSES)
        val shown = (0 until page.childCount).map { (page.getChildAt(it) as? TextView)?.text?.toString().orEmpty() }

        assertTrue(shown.any { "NOTICE" in it })
        assertEquals(emptyList<String>(), shown.filter { "<!--" in it })
    }
}
