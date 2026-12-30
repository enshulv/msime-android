/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.withSign

private const val RESISTANCE = 0.4f
private const val OVERSHOOT_DP = 32f
private const val PER_SECOND = 1000
private const val TAP_SLIP_DP = 18f

internal class CandidateScroll(
    private val view: View,
    private val furthest: (reach: Float) -> Float,
    private val settled: () -> Unit,
    private val vertical: Boolean = false
) {
    var offset = 0f
        private set
    var dragging = false
        private set
    private var coasting = false
    private var fromX = 0f
    private var fromOffset = 0f
    private var velocity: VelocityTracker? = null
    private val scroller = OverScroller(view.context)
    private val configuration = ViewConfiguration.get(view.context)

    val slop = configuration.scaledTouchSlop
    private val tapSlip = TAP_SLIP_DP * view.resources.displayMetrics.density

    fun drags(travel: Float): Boolean = abs(travel) > tapSlip

    fun dragOrigin(down: Float, now: Float): Float = down + tapSlip.withSign(now - down)

    fun track(event: MotionEvent) {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            forgetVelocity()
            velocity = VelocityTracker.obtain()
        }
        velocity?.addMovement(event)
    }

    fun stop(): Boolean {
        val was = coasting
        scroller.forceFinished(true)
        coasting = false
        return was
    }

    fun jumpTo(target: Float) {
        stop()
        dragging = false
        offset = maxOf(0f, target)
    }

    fun beginDrag(x: Float) {
        dragging = true
        fromX = x
        fromOffset = offset
    }

    fun dragTo(x: Float) {
        val wanted = fromOffset - (x - fromX)
        val most = maxOf(furthest(wanted), fromOffset)
        offset = when {
            wanted < 0f -> wanted * RESISTANCE
            wanted > most -> most + (wanted - most) * RESISTANCE
            else -> wanted
        }
        view.invalidate()
    }

    fun release() {
        if (!dragging) return
        dragging = false
        val speed = velocity?.run {
            computeCurrentVelocity(PER_SECOND, configuration.scaledMaximumFlingVelocity.toFloat())
            -(if (vertical) yVelocity else xVelocity)
        } ?: 0f
        forgetVelocity()
        if (abs(speed) >= configuration.scaledMinimumFlingVelocity && inBounds()) fling(speed) else rest()
    }

    fun rest() {
        if (inBounds()) settled() else springBack()
    }

    private fun inBounds(): Boolean = offset >= 0f && offset <= furthest(offset)

    fun advance() {
        if (!coasting) return
        if (scroller.computeScrollOffset()) {
            offset = scroller.currX.toFloat()
            view.postInvalidateOnAnimation()
            return
        }
        coasting = false
        settled()
    }

    private fun springBack() {
        val most = furthest(offset).roundToInt()
        coasting = scroller.springBack(offset.roundToInt(), 0, 0, most, 0, 0)
        if (coasting) view.postInvalidateOnAnimation() else settled()
    }

    private fun fling(speed: Float) {
        val from = offset.roundToInt()
        scroller.fling(from, 0, speed.roundToInt(), 0, 0, Int.MAX_VALUE, 0, 0)
        val most = furthest(scroller.finalX.toFloat()).roundToInt()
        val overshoot = (OVERSHOOT_DP * view.resources.displayMetrics.density).roundToInt()
        scroller.fling(from, 0, speed.roundToInt(), 0, 0, most, 0, 0, overshoot, 0)
        coasting = true
        view.postInvalidateOnAnimation()
    }

    private fun forgetVelocity() {
        velocity?.recycle()
        velocity = null
    }
}
