package app.msime.android.settings

import org.junit.Assert.assertFalse
import org.junit.Test

class ChoiceSettingTest {
    @Test
    fun aChoiceSettingIsNotAStringSettingSoItCannotBeReadWithoutValidation() {
        assertFalse(StringSetting::class.java.isAssignableFrom(ChoiceSetting::class.java))
    }
}
