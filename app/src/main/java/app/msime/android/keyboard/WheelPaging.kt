/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.view.InputDevice
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.sign

private const val ONE_NOTCH = 1f
private const val QUIET_BETWEEN_SWIPES_MILLIS = 150L

internal val MotionEvent.isWheelScroll: Boolean
    get() = actionMasked == MotionEvent.ACTION_SCROLL && isFromSource(InputDevice.SOURCE_CLASS_POINTER)

internal class WheelPaging {
    private var gathered = 0f
    private var swipeHasTurned = false
    private var lastScrollAt: Long? = null

    fun pagesFor(event: MotionEvent): Int {
        val amount = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
        val previous = lastScrollAt
        lastScrollAt = event.eventTime
        if (previous == null || event.eventTime - previous > QUIET_BETWEEN_SWIPES_MILLIS) forget()
        if (abs(amount) >= ONE_NOTCH) {
            forget()
            return towardsNext(amount)
        }
        if (swipeHasTurned) return 0
        if (gathered * amount < 0) gathered = 0f
        gathered += amount
        if (abs(gathered) < ONE_NOTCH) return 0
        swipeHasTurned = true
        return towardsNext(gathered).also { gathered = 0f }
    }

    private fun forget() {
        gathered = 0f
        swipeHasTurned = false
    }

    private fun towardsNext(amount: Float): Int = -sign(amount).toInt()
}
