package app.msime.android.panels

import kotlin.math.abs

enum class MicZone { NONE, LOCK, CANCEL }

class MicPress(
    private val holdMillis: Int,
    private val travel: Float,
    private val schedule: (Int, () -> Unit) -> () -> Unit,
    private val listener: Listener
) {
    interface Listener {
        fun tapped()

        fun holdStarted()

        fun moved(zone: MicZone)

        fun released(zone: MicZone)
    }

    private var startX = 0f
    private var startY = 0f
    private var pending: (() -> Unit)? = null
    private var holding = false
    private var pressed = false
    private var zone = MicZone.NONE

    fun down(x: Float, y: Float) {
        cancel()
        startX = x
        startY = y
        pressed = true
        zone = MicZone.NONE
        pending = schedule(holdMillis) {
            pending = null
            holding = true
            listener.holdStarted()
        }
    }

    fun move(x: Float, y: Float) {
        val next = zoneAt(x, y)
        if (holding) {
            if (next != zone) {
                zone = next
                listener.moved(next)
            }
        } else if (abs(x - startX) >= travel || abs(y - startY) >= travel) {
            forget()
        }
    }

    fun up(x: Float, y: Float) {
        if (!pressed) return
        val held = holding
        val released = zoneAt(x, y)
        forget()
        if (held) listener.released(released) else listener.tapped()
    }

    fun cancel() {
        val held = holding
        forget()
        if (held) listener.released(MicZone.CANCEL)
    }

    private fun forget() {
        pending?.invoke()
        pending = null
        pressed = false
        holding = false
    }

    private fun zoneAt(x: Float, y: Float): MicZone {
        val left = startX - x
        val up = startY - y
        return when {
            left >= travel && left >= up -> MicZone.CANCEL
            up >= travel -> MicZone.LOCK
            else -> MicZone.NONE
        }
    }
}
