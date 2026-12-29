/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.hypot

internal class Contact(val x: Float, val y: Float, val time: Long, val major: Float, val minor: Float)

internal fun contactAt(event: MotionEvent, index: Int) = Contact(
    event.getX(index),
    event.getY(index),
    event.eventTime,
    event.getTouchMajor(index),
    event.getTouchMinor(index)
)

internal enum class TouchTarget { TYPING, GUARDED, OTHER }

internal enum class Arrival { PRESS, IGNORE, REPLACE, WITHHOLD }

internal class Withheld(val pointer: Int, val contact: Contact)

private const val SAME_SPOT_DP = 24f
private const val SAME_FINGER_REACH_DP = 72f
private const val SAME_FINGER_MS = 35L
private const val EDGE_DP = 28f
private const val PALM_APART_DP = 120f
private const val PALM_LEAD_MS = 60L
private const val PALM_DWELL_MS = 80L
private const val GRAZE_REACH_DP = 50f
private const val GRAZE_GAP_MS = 40L
private const val GRAZE_MS = 30L
private const val TYPING_INSTANT_MS = 100L
private const val ROLLOVER_MS = 60L
private const val LARGE = 1.4f
private const val LARGE_FOR_GUARDED = 1.3f
private const val FLAT = 2f
private const val FLATTER_THAN_USUAL = 1.4f
private const val SAMPLES = 16
private const val ENOUGH_SAMPLES = 8
private const val LONG_AGO = Long.MIN_VALUE / 2

internal class StrayTouches(private val density: Float) {
    private val majors = FloatArray(SAMPLES)
    private val aspects = FloatArray(SAMPLES)
    private var samples = 0
    private var pressed: Contact? = null
    private var pressedTarget = TouchTarget.OTHER
    private var followsLift = false
    private var lifted: Contact? = null
    private var typedAt = LONG_AGO

    var withheld: Withheld? = null
        private set

    fun arrive(touch: Contact, target: TouchTarget, holding: Boolean, swiped: Boolean, width: Float): Arrival {
        val held = pressed.takeIf { holding }
        if (held != null) {
            val together = touch.time - held.time <= SAME_FINGER_MS
            val gap = apart(touch, held)
            if (together && gap < dp(SAME_SPOT_DP)) return Arrival.IGNORE
            if (together && gap < dp(SAME_FINGER_REACH_DP)) {
                val pad = misshapen(touch)
                val heldPad = misshapen(held)
                if (pad && !heldPad) return Arrival.IGNORE
                if (heldPad && !pad && !swiped) return Arrival.REPLACE
            }
        }
        if (target == TouchTarget.GUARDED && touch.time - typedAt in 0..TYPING_INSTANT_MS &&
            broad(touch, LARGE_FOR_GUARDED)
        ) {
            return Arrival.IGNORE
        }
        if (palmLike(touch, width) && (held != null || justLifted(touch, PALM_LEAD_MS))) return Arrival.WITHHOLD
        if (held != null && !swiped && target == TouchTarget.TYPING && givesWay(held, touch, width)) {
            return Arrival.REPLACE
        }
        return Arrival.PRESS
    }

    fun press(touch: Contact, target: TouchTarget) {
        followsLift = lifted?.let { justLifted(touch, GRAZE_GAP_MS) && apart(touch, it) <= dp(GRAZE_REACH_DP) } == true
        pressed = touch
        pressedTarget = target
        if (target == TouchTarget.TYPING) typedAt = touch.time
    }

    fun committed() {
        val touch = pressed ?: return
        if (pressedTarget == TouchTarget.TYPING) learn(touch)
    }

    fun lift(touch: Contact) {
        lifted = touch
    }

    fun grazed(upTime: Long): Boolean {
        val touch = pressed ?: return false
        return followsLift && upTime - touch.time < GRAZE_MS
    }

    fun withhold(pointer: Int, touch: Contact) {
        withheld = Withheld(pointer, touch)
    }

    fun takeWithheld(): Withheld? = withheld.also { withheld = null }

    fun rested(touch: Contact, now: Long): Boolean = now - touch.time >= PALM_DWELL_MS

    fun precedes(earlier: Contact, newcomer: Contact): Boolean =
        !rested(earlier, newcomer.time) && apart(earlier, newcomer) <= dp(PALM_APART_DP)

    fun pressedBefore(touch: Contact): Boolean = pressed?.let { it.time <= touch.time } == true

    fun typedWithheld(touch: Contact) {
        typedAt = maxOf(typedAt, touch.time)
    }

    fun strayAbove(touch: Contact, typingHeld: Boolean): Boolean {
        val since = touch.time - typedAt
        if (typingHeld && since in 0..ROLLOVER_MS) return true
        return abs(since) <= TYPING_INSTANT_MS && misshapen(touch)
    }

    fun forget() {
        withheld = null
    }

    private fun givesWay(held: Contact, newcomer: Contact, width: Float): Boolean {
        val since = newcomer.time - held.time
        if (pressedTarget == TouchTarget.GUARDED) {
            return since <= TYPING_INSTANT_MS && broad(held, LARGE_FOR_GUARDED)
        }
        return since <= PALM_LEAD_MS && palmLike(held, width) && apart(held, newcomer) > dp(PALM_APART_DP)
    }

    private fun justLifted(touch: Contact, within: Long): Boolean =
        lifted?.let { touch.time - it.time in 1..within } == true

    private fun palmLike(touch: Contact, width: Float): Boolean =
        (touch.x < dp(EDGE_DP) || touch.x > width - dp(EDGE_DP)) && broad(touch, LARGE)

    private fun misshapen(touch: Contact): Boolean = broad(touch, LARGE) || flat(touch)

    private fun broad(touch: Contact, times: Float): Boolean {
        val usual = usual(majors) ?: return false
        return touch.major > usual * times
    }

    private fun flat(touch: Contact): Boolean {
        val usual = usual(aspects) ?: return false
        if (touch.minor <= 0f) return false
        val aspect = touch.major / touch.minor
        return aspect >= FLAT && aspect >= usual * FLATTER_THAN_USUAL
    }

    private fun usual(values: FloatArray): Float? {
        val count = minOf(samples, SAMPLES)
        if (count < ENOUGH_SAMPLES) return null
        return values.copyOf(count).apply { sort() }[count / 2]
    }

    private fun learn(touch: Contact) {
        if (touch.major <= 0f || touch.minor <= 0f) return
        majors[samples % SAMPLES] = touch.major
        aspects[samples % SAMPLES] = touch.major / touch.minor
        samples++
    }

    private fun apart(a: Contact, b: Contact): Float = hypot(a.x - b.x, a.y - b.y)

    private fun dp(value: Float): Float = value * density
}
