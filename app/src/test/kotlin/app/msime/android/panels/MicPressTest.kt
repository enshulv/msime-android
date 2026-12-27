package app.msime.android.panels

import org.junit.Assert.assertEquals
import org.junit.Test

class MicPressTest {
    private val events = mutableListOf<String>()
    private var held: (() -> Unit)? = null

    private val press = MicPress(
        holdMillis = 300,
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

            override fun moved(zone: MicZone) {
                events.add("move $zone")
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
    fun slidingUpOrLeftPicksAZoneByTheLongerAxis() {
        for ((dx, dy, zone) in listOf(
            Triple(0f, -40f, MicZone.LOCK),
            Triple(-40f, 0f, MicZone.CANCEL),
            Triple(-50f, -45f, MicZone.CANCEL),
            Triple(-45f, -50f, MicZone.LOCK),
            Triple(0f, -39f, MicZone.NONE),
            Triple(60f, 0f, MicZone.NONE),
            Triple(0f, 60f, MicZone.NONE)
        )) {
            events.clear()
            press.down(100f, 100f)
            hold()
            press.up(100f + dx, 100f + dy)
            assertEquals("$dx $dy", "release $zone", events.last())
        }
    }

    @Test
    fun movingReportsOnlyChangesOfZone() {
        press.down(100f, 100f)
        hold()
        press.move(100f, 90f)
        press.move(100f, 40f)
        press.move(100f, 30f)
        press.move(100f, 100f)
        assertEquals(listOf("hold", "move LOCK", "move NONE"), events)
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
