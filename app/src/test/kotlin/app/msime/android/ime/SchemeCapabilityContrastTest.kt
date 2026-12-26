package app.msime.android.ime

import app.msime.android.service.ServiceHarness
import app.msime.android.service.settingsPreferences
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SchemeCapabilityContrastTest {
    private class Engine(
        val number: Int,
        val typed: String,
        val leftBySwitch: String,
        val shiftEnter: String,
        val apostrophe: String
    )

    private class Stored(val stored: Int, val engine: Int, val onNineKeys: Int, val swipes: Boolean)

    private val engines = listOf(
        Engine(0, "ni", "ni", "Enter", "Feed(char=', otherwise=Punctuate(char=', literal=false))"),
        Engine(1, "ni", "ni", "CommitQuanpin", "Feed(char=', otherwise=SelectAt(index=2))"),
        Engine(2, "64", "", "Enter", "Feed(char=', otherwise=SelectAt(index=2))"),
        Engine(3, "ni", "ni", "Enter", "Feed(char=', otherwise=SelectAt(index=2))"),
        Engine(4, "su", "", "Enter", "Feed(char=', otherwise=SelectAt(index=2))")
    )

    private val stored = listOf(
        Stored(0, 0, 0, true),
        Stored(1, 1, 1, true),
        Stored(2, 3, 3, false),
        Stored(3, 4, 0, false),
        Stored(UNKNOWN_STORED, 0, 0, false)
    )

    @Test
    fun theNumbersThatCrossTheBridgeStayAsPublished() {
        assertEquals(
            mapOf(
                "ZhuyinKeyKind" to listOf(
                    "CHAR", "SPACE", "ENTER", "BACKSPACE", "ESCAPE", "TAB", "UP", "DOWN", "LEFT", "RIGHT", "HOME",
                    "END", "DELETE", "INSERT", "PAGE_UP", "PAGE_DOWN", "NUMPAD", "OTHER"
                ),
                "ZhuyinOutcome" to listOf(
                    "PASS", "HANDLED", "OPEN_LIST", "CLOSE_LIST", "SELECT_HIGHLIGHTED", "SELECT_ON_PAGE",
                    "HIGHLIGHT_PREVIOUS", "HIGHLIGHT_NEXT", "PREVIOUS_PAGE", "NEXT_PAGE"
                ),
                "JapaneseForm" to listOf("Hiragana", "Katakana", "HalfWidthKatakana", "FullWidthLetters"),
                "PagingGroup" to listOf("MINUS_EQUAL", "COMMA_PERIOD", "BRACKETS", "TAB", "PAGE")
            ).mapValues { (_, names) -> names.mapIndexed { number, name -> "$name=$number" } },
            numbersUnderTest()
        )
    }

    @Test
    fun everySchemeHasItsOwnExpectations() {
        assertEquals(engineSchemeNumbers(), engines.map { it.number })
        assertEquals(chosenSchemeNumbers(), stored.map { it.stored }.filter { it != UNKNOWN_STORED })
    }

    @Test
    fun switchingLanguageLeavesLettersOnlyForSchemesThatTypeThem() {
        val harness = ServiceHarness()
        val seen = engines.map { row ->
            harness.useEngineScheme(row.number)
            row.typed.forEach {
                if (it.isDigit()) harness.engine.inputDigit(it) else harness.engine.inputLetter(it)
            }
            val before = harness.screen.length
            harness.input.leaveForLanguageSwitch()
            "${row.number} ${harness.screen.substring(before)}"
        }
        assertEquals(engines.map { "${it.number} ${it.leftBySwitch}" }, seen)
    }

    @Test
    fun hardwareKeysAskTheSchemeTheSameQuestions() {
        ServiceHarness()
        val settings = SettingsStore(FakeContext())
        assertEquals(
            engines.map { "${it.number} ${it.shiftEnter} ${it.apostrophe}" },
            engines.map {
                val enter = shiftEnter(it.number, settings).toString()
                "${it.number} $enter ${apostrophe(it.number, settings)}"
            }
        )
    }

    @Test
    fun theStoredSchemeBecomesTheSameEngineScheme() {
        val seen = stored.map { row ->
            settingsPreferences().edit().putInt("chinese_scheme", row.stored).putInt("keyboard_type", 0).commit()
            val harness = ServiceHarness()
            val engine = engineSchemeFor(SettingsStore(app.msime.android.service.application))
            val swipes = harness.swipesPinyinSymbols()
            settingsPreferences().edit().putInt("keyboard_type", SettingsStore.KEYBOARD_9).commit()
            "${row.stored} $engine ${harness.hardwareScheme()} $swipes"
        }
        assertEquals(stored.map { "${it.stored} ${it.engine} ${it.onNineKeys} ${it.swipes}" }, seen)
    }

    private companion object {
        const val UNKNOWN_STORED = 9
    }
}
