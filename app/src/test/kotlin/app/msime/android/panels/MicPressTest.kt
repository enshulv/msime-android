package app.msime.android.panels

import org.junit.Assert.assertEquals
import org.junit.Test

class MicPressTest {
    private val events = mutableListOf<String>()
    private var held: (() -> Unit)? = null

    private val press = MicPress(
        holdMillis = { 300 },
        travel = 40f,
        schedule = { millis, action ->
            assertEquals(300, millis)
            held = action
            ({ held = null })
        },
        listener = object : MicPress.Listener {
            override fun tapped() {
                events.add("tap")
            }

            override fun holdStarted() {
                events.add("hold")
            }

            override fun dragged(raised: Float, across: Float) {
                events.add("drag $raised $across")
            }

            override fun released(zone: MicZone) {
                events.add("release $zone")
            }
        }
    )

    private fun hold() = requireNotNull(held).invoke()

    @Test
    fun aShortTouchIsATap() {
        press.down(100f, 100f)
        press.up(101f, 100f)
        assertEquals(listOf("tap"), events)
        assertEquals(null, held)
    }

    @Test
    fun aLongTouchStartsAHoldAndReleasingEndsIt() {
        press.down(100f, 100f)
        hold()
        press.up(100f, 100f)
        assertEquals(listOf("hold", "release NONE"), events)
    }

    @Test
    fun liftingAHeldFingerAnywhereJustReleases() {
        for ((dx, dy) in listOf(0f to -60f, -60f to 0f, -50f to -20f, 60f to 0f)) {
            events.clear()
            press.down(100f, 100f)
            hold()
            press.up(100f + dx, 100f + dy)
            assertEquals("$dx $dy", "release NONE", events.last())
        }
    }

    @Test
    fun aHeldFingerReportsHowFarItHasRisenAndStrayed() {
        press.down(100f, 100f)
        press.move(101f, 99f)
        hold()
        press.move(110f, 40f)
        assertEquals(listOf("hold", "drag 60.0 10.0"), events)
    }

    @Test
    fun slidingAwayBeforeTheHoldDoesNothing() {
        press.down(100f, 100f)
        press.move(100f, 20f)
        assertEquals(null, held)
        press.up(100f, 20f)
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun aCancelledTouchCancelsAHoldAndForgetsATap() {
        press.down(100f, 100f)
        press.cancel()
        assertEquals(null, held)
        assertEquals(emptyList<String>(), events)
        press.down(100f, 100f)
        hold()
        press.cancel()
        assertEquals(listOf("hold", "release CANCEL"), events)
    }
}
