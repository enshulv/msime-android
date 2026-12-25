package app.msime.android.dictionary

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class DictionaryActivityTest {
    private fun texts(view: View): List<String> = when (view) {
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        is TextView -> listOf(view.text.toString())
        else -> emptyList()
    }

    @Test
    fun wordsFromTheOldDictionaryFileAreListedAfterTheUpgrade() {
        val directory = RuntimeEnvironment.getApplication().filesDir.apply { mkdirs() }
        File(directory, "user_dict.tsv").writeText("ni'hao\t你好呀鸭\t3\n")

        val activity = Robolectric.buildActivity(DictionaryActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()

        val shown = texts(activity.window.decorView)
        assertTrue(shown.toString(), shown.any { it.contains("你好呀鸭") })
        assertTrue(File(directory, "user_dict.tsv.migrated").isFile)
        assertTrue(File(directory, "userdata/snapshot.tsv").isFile)
    }

    @Test
    fun aLearnedEnglishWordIsListedWithoutItsInternalKey() {
        val directory = RuntimeEnvironment.getApplication().filesDir.apply { mkdirs() }
        File(directory, "user_dict.tsv").writeText("=msime\tMsime\t3\n")

        val activity = Robolectric.buildActivity(DictionaryActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()

        val shown = texts(activity.window.decorView).filter { it.contains("Msime") }
        assertTrue(shown.toString(), shown.isNotEmpty())
        assertTrue(shown.toString(), shown.none { it.contains("=msime") })
    }
}
