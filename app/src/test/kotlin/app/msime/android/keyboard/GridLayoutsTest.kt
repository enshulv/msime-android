package app.msime.android.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class GridLayoutsTest {
    private fun groups(rows: List<List<KeyboardLayouts.Key>>) = rows.dropLast(1).joinToString(" / ") { row ->
        row.mapNotNull { (it.action as? KeyAction.Group)?.letters }.joinToString(" ")
    }

    @Test
    fun fourteenKeysFollowTheSpecGroups() {
        assertEquals("qw er ty ui op / as df gh jk l / zx cv bn m", groups(KeyboardLayouts.fourteenKey()))
    }

    @Test
    fun eighteenKeysFollowTheSpecGroups() {
        assertEquals("q we rt y u io p / a sd fg h jk l / z xc v bn m", groups(KeyboardLayouts.eighteenKey()))
    }

    @Test
    fun everyLetterKeyIsCodedByItsFirstLetter() {
        val keys = KeyboardLayouts.fourteenKey().flatten().mapNotNull { it.action as? KeyAction.Group }
        assertEquals("qetuoadgjlzcbm", keys.map { it.code }.joinToString(""))
    }
}
