package app.msime.android.panels

import app.msime.android.R
import app.msime.android.keyboard.OneHanded
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private val plain = ToolStates()

private val stateful = mapOf(
    ToolbarTool.TRAD to listOf(plain, plain.copy(traditional = true)),
    ToolbarTool.PUNCT to listOf(plain, plain.copy(chinesePunctuation = false)),
    ToolbarTool.WIDTH to listOf(plain, plain.copy(fullWidth = true)),
    ToolbarTool.ONE_HANDED to listOf(plain, plain.copy(oneHanded = OneHanded.RIGHT))
)

private fun context() = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class ToolFaceTest {
    private fun glyph(tool: ToolbarTool, states: ToolStates) =
        context().getString((tool.face(states).icon as ToolIcon.Glyph).text)

    @Test
    fun scriptAndWidthAreWrittenAsTheCharacterOfTheState() {
        assertEquals(listOf("简", "繁"), stateful.getValue(ToolbarTool.TRAD).map { glyph(ToolbarTool.TRAD, it) })
        assertEquals(listOf("半", "全"), stateful.getValue(ToolbarTool.WIDTH).map { glyph(ToolbarTool.WIDTH, it) })
    }

    @Test
    fun everyStatefulToolWearsADifferentIconInEachStateSoColourIsNotNeeded() {
        stateful.forEach { (tool, states) ->
            assertNotEquals("$tool", tool.face(states[0]).icon, tool.face(states[1]).icon)
        }
    }

    @Test
    fun actionToolsKeepOneFaceWhateverTheStates() {
        val changed = ToolStates(true, false, true, OneHanded.LEFT)
        (ToolbarTool.entries - stateful.keys).forEach { tool ->
            assertEquals(tool.face(plain), tool.face(changed))
            assertEquals(context().getString(tool.title), tool.spoken(context(), changed))
        }
    }

    @Test
    fun spokenNamesCarryTheState() {
        fun said(tool: ToolbarTool, states: ToolStates) = tool.spoken(context(), states)
        assertEquals("简繁，简体", said(ToolbarTool.TRAD, plain))
        assertEquals("简繁，繁体", said(ToolbarTool.TRAD, plain.copy(traditional = true)))
        assertEquals("中英标点，中文标点", said(ToolbarTool.PUNCT, plain))
        assertEquals("中英标点，英文标点", said(ToolbarTool.PUNCT, plain.copy(chinesePunctuation = false)))
        assertEquals("全半角，半角", said(ToolbarTool.WIDTH, plain))
        assertEquals("全半角，全角", said(ToolbarTool.WIDTH, plain.copy(fullWidth = true)))
        assertEquals("单手模式，已关闭", said(ToolbarTool.ONE_HANDED, plain))
        assertEquals("单手模式，靠左", said(ToolbarTool.ONE_HANDED, plain.copy(oneHanded = OneHanded.LEFT)))
        assertEquals("单手模式，靠右", said(ToolbarTool.ONE_HANDED, plain.copy(oneHanded = OneHanded.RIGHT)))
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h800dp-mdpi")
    fun spokenNamesAreTranslatedWhileTheGlyphStaysTheSame() {
        assertEquals(
            "Simplified / Traditional, Traditional",
            ToolbarTool.TRAD.spoken(context(), plain.copy(traditional = true))
        )
        assertEquals("One-handed, Off", ToolbarTool.ONE_HANDED.spoken(context(), plain))
        assertEquals("简", glyph(ToolbarTool.TRAD, plain))
    }
}
