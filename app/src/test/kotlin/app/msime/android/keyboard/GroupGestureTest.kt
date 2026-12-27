package app.msime.android.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class GroupGestureTest {
    private val pair = KeyAction.Group("bn")

    @Test
    fun tappingSendsTheCodeOfTheKey() {
        assertEquals('b', pair.typed(KeyboardLayouts.ACTION_TAP))
        assertEquals('b', pair.typed(KeyboardLayouts.ACTION_SWIPE_UP))
        assertEquals('b', pair.typed(KeyboardLayouts.ACTION_SWIPE_DOWN))
    }

    @Test
    fun swipingSidewaysChoosesOneExactLetter() {
        assertEquals('B', pair.typed(KeyboardLayouts.ACTION_SWIPE_LEFT))
        assertEquals('N', pair.typed(KeyboardLayouts.ACTION_SWIPE_RIGHT))
        assertEquals('L', KeyAction.Group("l").typed(KeyboardLayouts.ACTION_SWIPE_RIGHT))
    }
}
