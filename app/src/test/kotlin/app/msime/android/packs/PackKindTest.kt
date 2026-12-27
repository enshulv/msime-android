package app.msime.android.packs

import org.junit.Assert.assertEquals
import org.junit.Test

class PackKindTest {
    @Test
    fun theNamesWrittenOnDevicesStayTheSame() {
        assertEquals(
            "sound command_table phrase_table helpcode wordbook symbol_set music effect script",
            PackKind.values().joinToString(" ") { it.id }
        )
    }

    @Test
    fun eachKindSaysHowManyMayBeOnAndWhoReadsIt() {
        assertEquals(
            listOf(
                "sound ONE_AT_A_TIME KEY_SOUNDS",
                "command_table UP_TO_SIXTEEN COMMAND_MODE",
                "phrase_table UP_TO_SIXTEEN PHRASE_CANDIDATES",
                "helpcode NEVER SCHEME_HELPCODE",
                "wordbook NEVER NOTHING_YET",
                "symbol_set ANY_NUMBER SYMBOL_PANEL",
                "music NEVER NOTHING_YET",
                "effect NEVER NOTHING_YET",
                "script NEVER NOTHING_YET"
            ),
            PackKind.values().map { "${it.id} ${it.enabling.name} ${it.reader.name}" }
        )
        assertEquals(16, Enabling.UP_TO_SIXTEEN.mostOn)
        assertEquals(1, Enabling.ONE_AT_A_TIME.mostOn)
    }
}
