package app.msime.android.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingValuesTest {
    private val readers: Map<String, (Int) -> Int> = mapOf(
        SettingKeys.AndroidEngineScheme.KEY to SettingKeys.AndroidEngineScheme::read,
        SettingKeys.AndroidInputMode.KEY to SettingKeys.AndroidInputMode::read,
        SettingKeys.AndroidKeyGrid.KEY to SettingKeys.AndroidKeyGrid::read,
        SettingKeys.InputShuangpinSchema.KEY to SettingKeys.InputShuangpinSchema::read
    )

    @Test
    fun unknownEnumValuesReadAsTheDefaultOnBothSides() {
        val cases = checkNotNull(javaClass.classLoader?.getResource("golden/option-values.txt"))
            .readText()
            .lineSequence()
            .filter { it.isNotBlank() }
            .map { it.trim().split(' ') }
            .filter { it[0] in readers }
            .toList()
        assertEquals(10, cases.size)
        cases.forEach { (key, stored, expected) ->
            assertEquals("$key $stored", expected.toInt(), readers.getValue(key)(stored.toInt()))
        }
    }
}
