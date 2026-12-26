package app.msime.android.service

import android.view.MotionEvent
import android.view.View
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyAlternatives
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.panels.KeyboardPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TouchSymbolTest {
    private fun shuangpin(layout: Int, vararg switches: Pair<String, Boolean>): ServiceHarness {
        val editor = settingsPreferences().edit().putInt("chinese_scheme", 1).putInt("shuangpin_scheme", layout)
        switches.forEach { (key, on) -> editor.putBoolean(key, on) }
        editor.commit()
        return ServiceHarness()
    }

    private fun ServiceHarness.private(name: String): Any {
        val field = service.javaClass.getDeclaredField(name).also { it.isAccessible = true }
        return checkNotNull(field.get(service))
    }

    private val ServiceHarness.keyboard: KeyboardView get() = private("keyboardView") as KeyboardView

    private fun ServiceHarness.field(name: String): List<*> =
        KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(keyboard) as List<*>

    private fun ServiceHarness.shownKeys(): List<KeyboardLayouts.Key> =
        field("rows").flatMap { row -> (row as List<*>).map { it as KeyboardLayouts.Key } }

    private fun ServiceHarness.tap(label: String) =
        service.onKey(shownKeys().single { it.label == label }, KeyboardLayouts.ACTION_TAP)

    private fun ServiceHarness.longPressPick(key: String, choice: String) {
        val offered = checkNotNull(KeyAlternatives.of(shownKeys().single { it.label == key }.action))
        press(offered.action(offered.labels.single { it == choice }))
    }

    private fun ServiceHarness.swipeDown(label: String) {
        keyboard.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        keyboard.layout(0, 0, keyboard.measuredWidth, keyboard.measuredHeight)
        val rows = field("rows")
        val row = rows.indexOfFirst { line -> (line as List<*>).any { (it as KeyboardLayouts.Key).label == label } }
        val column = (rows[row] as List<*>).indexOfFirst { (it as KeyboardLayouts.Key).label == label }
        val cell = (field("keyRects")[row] as List<*>)[column] as android.graphics.RectF
        listOf(MotionEvent.ACTION_DOWN to 0f, MotionEvent.ACTION_MOVE to 40f, MotionEvent.ACTION_UP to 40f)
            .forEach { (action, moved) ->
                val event = MotionEvent.obtain(0, 0, action, cell.centerX(), cell.centerY() + moved, 0)
                keyboard.onTouchEvent(event)
                event.recycle()
            }
    }

    private fun ServiceHarness.pickFromSymbolPage(text: String) {
        val method = service.javaClass.getDeclaredMethod("panelActions").also { it.isAccessible = true }
        (method.invoke(service) as KeyboardPanel.Actions).commit(text)
    }

    private fun backtickHelpcode() = shuangpin(
        0,
        "helpcode.shuangpin_helpcode" to true,
        "helpcode.shuangpin_helpcode_direct" to false,
        "helpcode.shuangpin_helpcode_trigger_backtick" to true
    )

    @Test
    fun theSemicolonKeyTypesIngOnEveryLayoutThatNeedsIt() {
        for (layout in listOf(3, 4, 5)) {
            val harness = shuangpin(layout)
            harness.type("m")
            harness.tap(";")
            assertEquals("m;", harness.engine.raw())
            assertTrue(harness.committed.isEmpty())
        }
    }

    @Test
    fun layoutsWithoutASemicolonFinalKeepTheirKeys() {
        assertTrue(shuangpin(0).shownKeys().none { it.label == ";" })
    }

    @Test
    fun theSemicolonKeyIsOrdinaryPunctuationOutsideAComposition() {
        val harness = shuangpin(3)
        harness.tap(";")
        assertEquals(listOf("；"), harness.committed)
    }

    @Test
    fun aBacktickFromALongPressGuidesAHelpcode() {
        val harness = backtickHelpcode()
        harness.type("aa")
        harness.longPressPick("z", "`")
        harness.type("ek")
        assertEquals("aa`ek", harness.engine.raw())
        assertEquals("阿", harness.engine.candidates().first().text)
        assertTrue(harness.committed.isEmpty())
    }

    @Test
    fun aBacktickFromASwipeGuidesAHelpcodeToo() {
        val harness = backtickHelpcode()
        harness.type("aa")
        harness.swipeDown("z")
        assertEquals("aa`", harness.engine.raw())
        assertTrue(harness.committed.isEmpty())
    }

    @Test
    fun aSwipeTheEngineRefusesWhileComposingStillTypesTheLetter() {
        val harness = shuangpin(0)
        harness.type("ni")
        harness.swipeDown("a")
        assertEquals("nia", harness.engine.raw())
        assertTrue(harness.committed.isEmpty())
    }

    @Test
    fun aSlashFromTheSymbolPageClosesADirectHelpcode() {
        val harness = shuangpin(0, "helpcode.shuangpin_direct_helpcode" to true)
        harness.type("uiaa")
        harness.pickFromSymbolPage("/")
        assertEquals("uiaa/", harness.engine.raw())
        assertTrue(harness.committed.isEmpty())
    }

    @Test
    fun aFullWidthSymbolFromTheSymbolPageReachesTheEngineAsItsKey() {
        val harness = shuangpin(3)
        harness.type("m")
        harness.pickFromSymbolPage("；")
        assertEquals("m;", harness.engine.raw())
    }

    @Test
    fun aSymbolTheEngineRefusesIsStillPunctuation() {
        val harness = shuangpin(0)
        harness.type("ni")
        val first = harness.engine.candidates().first().text
        harness.pickFromSymbolPage("@")
        assertEquals("$first@", harness.committed.joinToString(""))
    }
}
