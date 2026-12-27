package app.msime.android.ime

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import app.msime.android.data.GlyphFilter
import app.msime.android.keyboard.KeyAction
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.packs.commandManifest
import app.msime.android.service.ServiceHarness
import app.msime.android.service.application
import app.msime.android.service.engineOrNull
import app.msime.android.service.settingsPreferences
import app.msime.android.settings.SettingKeys
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PackCommandTypingTest {
    @After
    fun restoreTheGlyphProbe() {
        GlyphFilter.glyphs = GlyphFilter.deviceGlyphs
    }

    @Before
    fun installACommandTable() {
        GlyphFilter.glyphs = { true }
        val directory = File(application.filesDir, "packs/command_table/sig").apply { mkdirs() }
        File(directory, "plugin.toml").writeText(commandManifest(template = "示例名 {date:%Y}"))
        assertTrue(PackStore.at(application.filesDir).setEnabled(PackKind.COMMAND_TABLE, "sig", true))
    }

    private fun switchedOn() = settingsPreferences().edit().putBoolean("utility.command", true).commit()

    private fun keyboard(inputType: Int = InputType.TYPE_CLASS_TEXT): ServiceHarness {
        val keyboard = ServiceHarness(inputType)
        keyboard.service.onStartInputView(EditorInfo().also { it.inputType = inputType }, false)
        awaitPacks()
        return keyboard
    }

    private fun ServiceHarness.slash() = press(KeyAction.Punctuation('/'))

    private fun ServiceHarness.listed() = service.engineOrNull!!.candidates().map { it.text }

    private val ServiceHarness.composing get() = service.engineOrNull!!.composing()

    @Test
    fun aCommandFromAnEnabledTableIsTypedAfterTheSlash() {
        switchedOn()
        val keyboard = keyboard()

        keyboard.slash()
        assertEquals("/", keyboard.listed().first())
        keyboard.type("sig")

        assertTrue(keyboard.listed().first().matches(Regex("示例名 \\d{4}")))
    }

    @Test
    fun theSpaceAfterABareSlashTypesTheSlash() {
        switchedOn()
        val keyboard = keyboard()

        keyboard.slash()
        keyboard.press(KeyAction.Space)

        assertEquals("/", keyboard.committed.last())
        assertFalse(keyboard.composing)
    }

    @Test
    fun aSlashFromTheSymbolKeysEntersTheSameWay() {
        switchedOn()
        val keyboard = keyboard()

        keyboard.press(KeyAction.Literal("/"))

        assertTrue(keyboard.composing)
    }

    @Test
    fun aDigitAfterABareSlashFromAPluggedKeyboardIsTypedAfterTheSlash() {
        switchedOn()
        val keyboard = keyboard()

        keyboard.hardware(KeyEvent.KEYCODE_SLASH)
        keyboard.hardware(KeyEvent.KEYCODE_2)

        assertEquals("/2", keyboard.committed.joinToString(""))
        assertFalse(keyboard.composing)
    }

    @Test
    fun withEnglishPunctuationTheSlashIsTypedAsItIs() {
        switchedOn()
        settingsPreferences().edit().putBoolean(SettingKeys.AndroidChinesePunctuation.STORAGE, false).commit()
        val keyboard = keyboard()

        keyboard.slash()

        assertFalse(keyboard.composing)
    }

    @Test
    fun addressesAndPasswordsTakeThePlainSlashFromTheSymbolKeysToo() {
        switchedOn()
        val text = InputType.TYPE_CLASS_TEXT
        for (inputType in listOf(
            text or InputType.TYPE_TEXT_VARIATION_URI,
            text or InputType.TYPE_TEXT_VARIATION_PASSWORD
        )) {
            val keyboard = keyboard(inputType)

            keyboard.press(KeyAction.Literal("/"))

            assertFalse("$inputType", keyboard.composing)
            keyboard.retire()
        }
    }

    private fun ServiceHarness.hardware(code: Int) {
        service.onKeyDown(code, KeyEvent(KeyEvent.ACTION_DOWN, code))
        service.onKeyUp(code, KeyEvent(KeyEvent.ACTION_UP, code))
    }

    @Test
    fun withTheSwitchOffTheSlashIsTypedAsBefore() {
        val keyboard = keyboard()

        keyboard.slash()

        assertFalse(keyboard.composing)
        assertEquals(1, keyboard.committed.size)
    }

    @Test
    fun addressesPasswordsAndNumbersTakeThePlainSlash() {
        switchedOn()
        val text = InputType.TYPE_CLASS_TEXT
        for (inputType in listOf(
            text or InputType.TYPE_TEXT_VARIATION_URI,
            text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            text or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_NUMBER
        )) {
            val keyboard = keyboard(inputType)

            keyboard.slash()

            assertFalse("$inputType", keyboard.composing)
            keyboard.retire()
        }
    }
}
