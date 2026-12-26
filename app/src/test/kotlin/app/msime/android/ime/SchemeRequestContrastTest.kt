package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.engine.Departure
import app.msime.android.engine.leave
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SchemeRequestContrastTest {
    private class Asked(val scheme: Int, val whole: String, val partial: String)

    private val context = RuntimeEnvironment.getApplication()

    private val asked = listOf(
        Asked(0, "ni'hao [ni, hao]", "ni'h null"),
        Asked(1, "ni'hao [ni, hao]", "null null"),
        Asked(2, "ni'hao [ni, hao]", "ni'h null"),
        Asked(3, "null null", "null null"),
        Asked(4, "null null", "null null")
    )

    private val storedSchemesThatLoadACodeTable = listOf(2)

    private fun MsimeEngine.askedFor(scheme: Int, typed: String): String {
        leave(Departure.CANCELLED)
        typed.forEach { inputLetter(it) }
        val snapshot = requireNotNull(snapshotNumbered(scheme))
        return "${RequestRules.cloudText(snapshot)} ${RequestRules.aiSyllables(snapshot)}"
    }

    @Test
    fun cloudAndAiCandidatesAreAskedForByTheSameSchemes() {
        MsimeEngine().use { engine ->
            BundledDictionaries.open(engine, context)
            engine.useNumberedScheme(0)
            assertEquals(
                asked.map { "${it.scheme} ${it.whole} ${it.partial}" },
                asked.map { "${it.scheme} ${engine.askedFor(it.scheme, "nihao")} ${engine.askedFor(it.scheme, "nih")}" }
            )
        }
    }

    @Test
    fun onlyTheCodeTableSchemeLoadsACodeTable() {
        val loaded = (0..3).filter { stored ->
            MsimeEngine().use { engine ->
                BundledDictionaries.open(engine, context)
                val settings = SettingsStore(FakeContext())
                settings.raw().edit().putInt("chinese_scheme", stored).commit()
                EngineConfigurator(context, settings) {}.apply(engine, SettingsStore.KEYBOARD_26)
                engine.useNumberedScheme(CODE_TABLE_SCHEME)
                engine.inputLetter('g')
                engine.candidates().any { it.source == CODE_TABLE_SOURCE }
            }
        }
        assertEquals(storedSchemesThatLoadACodeTable, loaded)
    }

    private companion object {
        const val CODE_TABLE_SCHEME = 3
        const val CODE_TABLE_SOURCE = "wubi"
    }
}
