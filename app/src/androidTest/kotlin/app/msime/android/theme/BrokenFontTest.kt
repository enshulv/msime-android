@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package app.msime.android.theme

import android.content.Context
import android.test.InstrumentationTestCase
import app.msime.android.settings.SettingKeys
import java.io.File

class BrokenFontTest : InstrumentationTestCase() {
    private val context: Context by lazy { instrumentation.targetContext }
    private val stored by lazy { File(context.filesDir, "fonts") }
    private var chosen: String? = null

    override fun setUp() {
        super.setUp()
        chosen = preference()
    }

    override fun tearDown() {
        DAMAGED.forEach { (name, _) -> File(stored, name).delete() }
        choose(chosen)
        super.tearDown()
    }

    fun testADamagedFontIsRefusedAtImportInsteadOfCrashing() {
        val library = Fonts.library(context)
        val before = library.choices()

        for ((name, bytes) in DAMAGED) {
            assertEquals(name, FontImport.Unreadable, library.import(name, bytes.inputStream()))
        }
        assertEquals(before, library.choices())
    }

    fun testAFontFileDamagedAfterImportStillLeavesAUsableTypeface() {
        stored.mkdirs()
        for ((name, bytes) in DAMAGED) {
            File(stored, name).writeBytes(bytes)
            choose(FontLibrary.PREFIX + name)

            assertNotNull(Fonts.regular(context))
            assertNotNull(Fonts.medium(context))
        }
    }

    private fun preference(): String? = ThemeManager.prefs(context).getString(SettingKeys.AppearanceFont.STORAGE, null)

    private fun choose(value: String?) {
        val editor = ThemeManager.prefs(context).edit()
        if (value == null) {
            editor.remove(SettingKeys.AppearanceFont.STORAGE)
        } else {
            editor.putString(SettingKeys.AppearanceFont.STORAGE, value)
        }
        editor.commit()
    }

    private companion object {
        val DAMAGED = listOf(
            "text.ttf" to "not a font".toByteArray(),
            "empty.ttf" to ByteArray(0),
            "header.ttf" to byteArrayOf(0, 1, 0, 0, 0, 16, 0, 0, 0, 0, 0, 0),
            "zeros.ttf" to ByteArray(4096)
        )
    }
}
