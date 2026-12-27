package app.msime.android.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CustomSchemeChoiceTest {
    private val settings = SettingsStore(RuntimeEnvironment.getApplication())
    private val choice = CustomSchemeChoice(settings)

    @Test
    fun aBuiltinLayoutClearsTheCustomOne() {
        choice.useLayout("mine")
        assertEquals("mine", choice.customLayout())
        choice.useBuiltinLayout(3)
        assertNull(choice.customLayout())
        assertEquals(3, settings.shuangpinScheme())
    }

    @Test
    fun deletingTheLayoutInUseGoesBackToXiaohe() {
        choice.useBuiltinLayout(3)
        choice.useLayout("mine")
        choice.forgetLayout("other")
        assertEquals("mine", choice.customLayout())
        choice.forgetLayout("mine")
        assertNull(choice.customLayout())
        assertEquals(0, settings.shuangpinScheme())
    }

    @Test
    fun deletingATableInUseGoesBackToLantianWhereverItWasUsed() {
        choice.useTable(HelpcodeUse.QUANPIN, "custom/mine")
        choice.useTable(HelpcodeUse.SHUANGPIN, "xiaohe")
        choice.forgetTable("mine")
        assertEquals("lantian", choice.table(HelpcodeUse.QUANPIN))
        assertEquals("xiaohe", choice.table(HelpcodeUse.SHUANGPIN))
    }
}
