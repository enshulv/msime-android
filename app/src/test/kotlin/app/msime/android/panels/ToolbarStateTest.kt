package app.msime.android.panels

import android.animation.ValueAnimator
import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import app.msime.android.R
import app.msime.android.keyboard.OneHanded
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

private const val TINT = 0xFF000000.toInt()
private const val FRAME_MILLIS = 10L

private fun animatorScale(scale: Float) = ReflectionHelpers.callStaticMethod<Any?>(
    ValueAnimator::class.java,
    "setDurationScale",
    ClassParameter.from(Float::class.javaPrimitiveType, scale)
)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class ToolbarStateTest {
    private val screen = Robolectric.buildActivity(Activity::class.java).setup().get()
        .apply { setTheme(R.style.Theme_Msime) }
    private val plain = ToolStates()
    private val bar = ToolbarView(screen).apply {
        screen.setContentView(this)
        show(listOf(ToolbarTool.TRAD, ToolbarTool.ONE_HANDED), TINT, plain)
    }
    private val script get() = button("简繁")
    private val hand get() = button("单手模式")

    private fun button(name: String): ImageButton {
        fun all(view: View): List<View> {
            val group = view as? ViewGroup ?: return listOf(view)
            return listOf(view) + (0 until group.childCount).flatMap { all(group.getChildAt(it)) }
        }
        return all(bar).filterIsInstance<ImageButton>().first { it.contentDescription.startsWith(name) }
    }

    private fun ImageButton.face() = drawable as ToolDrawable

    private fun pass(millis: Long) = repeat((millis / FRAME_MILLIS).toInt()) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MILLIS))
    }

    @Before
    fun drawFramesAsTimePasses() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MILLIS))
    }

    @After
    fun finishAnimators() {
        pass(500)
        animatorScale(1f)
    }

    @Test
    fun aNewStateChangesTheSameButtonInPlace() {
        val before = script
        bar.update(plain.copy(traditional = true))
        assertSame(before, script)
        assertEquals(ToolIcon.Word(ToolbarTool.TRAD.word(plain.copy(traditional = true))), script.face().icon)
        assertEquals("简繁，繁体", script.contentDescription)
    }

    @Test
    fun theSwapTakesAboutASeventhOfASecond() {
        bar.update(plain.copy(traditional = true))
        assertTrue(script.face().swapping)
        pass(80)
        assertTrue(script.face().swapping)
        pass(100)
        assertFalse(script.face().swapping)
    }

    @Test
    fun aButtonWhoseStateStaysDoesNotMove() {
        bar.update(plain.copy(traditional = true))
        assertFalse(hand.face().swapping)
    }

    @Test
    fun withAnimationsOffTheFaceIsReplacedAtOnce() {
        animatorScale(0f)
        bar.update(plain.copy(traditional = true))
        assertFalse(script.face().swapping)
    }

    @Test
    fun changesArrivingMidSwapEndOnTheLastOne() {
        bar.update(plain.copy(traditional = true))
        pass(40)
        bar.update(plain)
        pass(40)
        bar.update(plain.copy(traditional = true))
        pass(300)
        assertEquals("简繁，繁体", script.contentDescription)
        assertFalse(script.face().swapping)
    }

    @Test
    fun theOneHandedButtonIsMarkedOnlyWhileOn() {
        assertFalse(hand.isSelected)
        bar.update(plain.copy(oneHanded = OneHanded.LEFT))
        assertTrue(hand.isSelected)
        bar.update(plain)
        assertFalse(hand.isSelected)
    }

    @Test
    fun aRebuiltBarStartsOnTheStateWithoutMoving() {
        bar.show(listOf(ToolbarTool.TRAD), TINT, plain.copy(traditional = true))
        assertFalse(script.face().swapping)
        assertEquals("简繁，繁体", script.contentDescription)
    }

    @Test
    fun theEditorDrawsBothItsRowAndItsGridFromTheSameStates() {
        val editor = ToolbarEditorView(screen)
        val states = plain.copy(traditional = true)
        editor.show(ToolbarOrder.of(listOf("trad"), ToolbarRules(emptyList(), 6)), states)
        fun icons(view: android.view.View): List<ToolIcon> {
            val own = listOfNotNull(((view as? android.widget.ImageView)?.drawable as? ToolDrawable)?.icon)
            val group = view as? android.view.ViewGroup ?: return own
            return own + (0 until group.childCount).flatMap { icons(group.getChildAt(it)) }
        }
        val wanted = ToolbarTool.TRAD.face(states).icon
        assertEquals(2, icons(editor).count { it == wanted })
        editor.update(plain)
        assertEquals(2, icons(editor).count { it == ToolbarTool.TRAD.face(plain).icon })
    }
}
