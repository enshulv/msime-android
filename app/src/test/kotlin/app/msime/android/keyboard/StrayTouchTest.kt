/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val TIP = 44f
private const val TIP_ACROSS = 38f
private const val PAD = 70f
private const val PAD_ACROSS = 52f
private const val WIDTH = 411
private const val STRIP_HEIGHT = 46

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class StrayTouchTest {
    private class Finger(val id: Int, var x: Float, var y: Float, val major: Float, val minor: Float) {
        var since = 0L
    }

    private val typed = mutableListOf<Pair<KeyAction, Int>>()
    private var clicks = 0
    private val down = mutableListOf<Finger>()
    private var gestureSince = 0L
    private var board = KeyboardLayout.QWERTY

    private val keyboard by lazy {
        KeyboardView(RuntimeEnvironment.getApplication()).apply {
            setLayout(board)
            setListener(object : KeyboardView.Listener {
                override fun onKey(key: KeyboardLayouts.Key, action: Int) {
                    typed.add(key.action to action)
                }

                override fun onHeightChanged() = Unit
            })
            measure(
                View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            layout(0, 0, measuredWidth, measuredHeight)
        }
    }

    private val strip by lazy {
        TopStripFrame(RuntimeEnvironment.getApplication()).apply {
            val candidate = View(context)
            candidate.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_UP) clicks++
                true
            }
            addView(candidate)
            below = keyboard
            measure(
                View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(STRIP_HEIGHT, View.MeasureSpec.EXACTLY)
            )
            layout(0, 0, WIDTH, STRIP_HEIGHT)
        }
    }

    private fun place(wanted: KeyAction): RectF {
        keyboard
        fun field(name: String): Any? = KeyboardView::class.java.getDeclaredField(name)
            .also { it.isAccessible = true }
            .get(keyboard)
        val rows = field("rows") as List<*>
        val rects = field("keyRects") as List<*>
        rows.forEachIndexed { r, row ->
            (row as List<*>).forEachIndexed { c, key ->
                if ((key as KeyboardLayouts.Key).action == wanted) return (rects[r] as List<*>)[c] as RectF
            }
        }
        error("no key $wanted")
    }

    private fun send(action: Int, finger: Finger) {
        val properties = Array(down.size) { i -> MotionEvent.PointerProperties().also { it.id = down[i].id } }
        val coordinates = Array(down.size) { i ->
            MotionEvent.PointerCoords().also {
                it.x = down[i].x
                it.y = down[i].y
                it.touchMajor = down[i].major
                it.touchMinor = down[i].minor
            }
        }
        val masked = action or (down.indexOf(finger) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        val event = MotionEvent.obtain(
            gestureSince, SystemClock.uptimeMillis(), masked, down.size, properties, coordinates,
            0, 0, 1f, 1f, 0, 0, 0, 0
        )
        keyboard.onTouchEvent(event)
        event.recycle()
    }

    private fun touch(x: Float, y: Float, major: Float = TIP, minor: Float = TIP_ACROSS): Finger {
        keyboard
        val id = (0..9).first { candidate -> down.none { it.id == candidate } }
        val finger = Finger(id, x, y, major, minor)
        if (down.isEmpty()) gestureSince = SystemClock.uptimeMillis()
        finger.since = SystemClock.uptimeMillis()
        down.add(finger)
        send(if (down.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN, finger)
        return finger
    }

    private fun press(action: KeyAction, major: Float = TIP, minor: Float = TIP_ACROSS): Finger {
        val key = place(action)
        return touch(key.centerX(), key.centerY(), major, minor)
    }

    private fun move(finger: Finger, dx: Float, dy: Float) {
        finger.x += dx
        finger.y += dy
        send(MotionEvent.ACTION_MOVE, finger)
    }

    private fun lift(finger: Finger) {
        send(if (down.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, finger)
        down.remove(finger)
    }

    private fun rest(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun letter(char: Char) = KeyAction.Letter(char)

    private fun tapped(vararg actions: KeyAction) = actions.map { it to KeyboardLayouts.ACTION_TAP }

    private fun tap(action: KeyAction, major: Float = TIP, minor: Float = TIP_ACROSS) {
        val finger = press(action, major, minor)
        rest(70)
        lift(finger)
        rest(120)
    }

    private fun warmUp(major: Float = TIP, minor: Float = TIP_ACROSS) {
        repeat(10) { tap(letter("asdfghjkln"[it]), major, minor) }
        rest(1000)
        typed.clear()
    }

    private fun stripTouch(action: Int, since: Long, major: Float, minor: Float) {
        val properties = arrayOf(MotionEvent.PointerProperties().also { it.id = 9 })
        val coordinates = arrayOf(
            MotionEvent.PointerCoords().also {
                it.x = 100f
                it.y = 10f
                it.touchMajor = major
                it.touchMinor = minor
            }
        )
        val event = MotionEvent.obtain(
            since, SystemClock.uptimeMillis(), action, 1, properties, coordinates, 0, 0, 1f, 1f, 0, 0, 0, 0
        )
        strip.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun stripDown(major: Float = TIP, minor: Float = TIP_ACROSS): Long {
        val since = SystemClock.uptimeMillis()
        stripTouch(MotionEvent.ACTION_DOWN, since, major, minor)
        return since
    }

    private fun stripUp(since: Long, major: Float = TIP, minor: Float = TIP_ACROSS) {
        stripTouch(MotionEvent.ACTION_UP, since, major, minor)
        rest(10)
    }

    @Test
    fun rolloverFromOneThumbToTheOtherTypesBothAtOnce() {
        warmUp()
        val first = press(letter('n'))
        rest(20)
        val second = press(letter('i'))
        assertEquals(tapped(letter('n')), typed)
        rest(30)
        lift(first)
        rest(30)
        lift(second)
        assertEquals(tapped(letter('n'), letter('i')), typed)
    }

    @Test
    fun adjacentKeysPressedTogetherBothType() {
        warmUp()
        val first = press(letter('g'))
        val second = press(letter('h'))
        rest(60)
        lift(first)
        lift(second)
        assertEquals(tapped(letter('g'), letter('h')), typed)
    }

    @Test
    fun adjacentKeysPressedTogetherByTwoBroadThumbsBothType() {
        warmUp(PAD, PAD_ACROSS)
        val first = press(letter('g'), PAD, PAD_ACROSS)
        val second = press(letter('b'), PAD, PAD_ACROSS)
        rest(60)
        lift(first)
        lift(second)
        assertEquals(tapped(letter('g'), letter('b')), typed)
    }

    @Test
    fun aLargeSecondPointBesideTheFirstTypesNothing() {
        warmUp()
        val first = press(letter('g'))
        rest(10)
        val pad = press(letter('h'), PAD, PAD_ACROSS)
        rest(60)
        lift(first)
        lift(pad)
        assertEquals(tapped(letter('g')), typed)
    }

    @Test
    fun aFlatSecondPointBesideTheFirstTypesNothing() {
        warmUp()
        val first = press(letter('g'))
        val pad = press(letter('h'), 52f, 22f)
        rest(60)
        lift(pad)
        lift(first)
        assertEquals(tapped(letter('g')), typed)
    }

    @Test
    fun aLargeFirstPointGivesWayToTheTipBesideIt() {
        warmUp()
        val pad = press(letter('g'), PAD, PAD_ACROSS)
        rest(10)
        val tip = press(letter('h'))
        rest(60)
        lift(pad)
        lift(tip)
        assertEquals(tapped(letter('h')), typed)
    }

    @Test
    fun aLargeContactAlongsideAFarKeyIsStillTyped() {
        warmUp()
        val first = press(letter('s'))
        val second = press(letter('k'), PAD, PAD_ACROSS)
        rest(60)
        lift(first)
        lift(second)
        assertEquals(tapped(letter('s'), letter('k')), typed)
    }

    @Test
    fun aLargeContactShortlyAfterAnAdjacentKeyIsStillTyped() {
        warmUp()
        val first = press(letter('g'))
        rest(60)
        val second = press(letter('h'), PAD, PAD_ACROSS)
        rest(60)
        lift(first)
        lift(second)
        assertEquals(tapped(letter('g'), letter('h')), typed)
    }

    @Test
    fun twoPointsOnOneSpotTypeOnceWithoutContactSizes() {
        val at = place(letter('g'))
        val first = touch(at.centerX(), at.centerY(), 0f, 0f)
        val second = touch(at.centerX() + 8f, at.centerY() + 6f, 0f, 0f)
        rest(60)
        lift(first)
        lift(second)
        assertEquals(tapped(letter('g')), typed)
    }

    @Test
    fun aPhoneWithoutContactSizesKeepsBothAdjacentKeys() {
        warmUp(0f, 0f)
        val first = press(letter('g'), 0f, 0f)
        val second = press(letter('h'), 0f, 0f)
        rest(60)
        lift(first)
        lift(second)
        assertEquals(tapped(letter('g'), letter('h')), typed)
    }

    @Test
    fun aPhoneWithOneFixedContactSizeKeepsBothAdjacentKeys() {
        warmUp(30f, 12f)
        val first = press(letter('g'), 30f, 12f)
        val second = press(letter('h'), 30f, 12f)
        rest(60)
        lift(first)
        lift(second)
        assertEquals(tapped(letter('g'), letter('h')), typed)
    }

    private fun palm(major: Float = PAD, minor: Float = PAD_ACROSS): Finger {
        val at = place(letter('l'))
        return touch(WIDTH - 4f, at.centerY(), major, minor)
    }

    @Test
    fun aPalmRestingAtTheEdgeTypesNothingWhileTypingGoesOn() {
        warmUp()
        val first = press(letter('d'))
        rest(20)
        val resting = palm()
        lift(first)
        rest(60)
        tap(letter('f'))
        rest(20)
        lift(resting)
        rest(600)
        assertEquals(tapped(letter('d'), letter('f')), typed)
    }

    @Test
    fun aPalmThatLandsJustBeforeTheFingerTypesNothing() {
        warmUp()
        val resting = palm()
        rest(30)
        val finger = press(letter('d'))
        rest(100)
        lift(finger)
        lift(resting)
        assertEquals(tapped(letter('d')), typed)
    }

    @Test
    fun aQuickTapAtTheEdgeWithABroadThumbIsTypedInOrder() {
        warmUp()
        val first = press(letter('d'))
        rest(20)
        val edge = press(letter('p'), PAD, PAD_ACROSS)
        rest(50)
        lift(edge)
        lift(first)
        assertEquals(tapped(letter('d'), letter('p')), typed)
    }

    @Test
    fun aFingertipHeldAtTheEdgeIsTyped() {
        warmUp()
        val first = press(letter('d'))
        rest(20)
        val edge = press(letter('p'))
        rest(150)
        lift(first)
        lift(edge)
        assertEquals(tapped(letter('d'), letter('p')), typed)
    }

    @Test
    fun aBroadFingerHeldAtTheEdgeOnItsOwnIsTyped() {
        warmUp()
        tap(letter('p'), PAD, PAD_ACROSS)
        val alone = press(letter('p'), PAD, PAD_ACROSS)
        rest(150)
        lift(alone)
        assertEquals(tapped(letter('p'), letter('p')), typed)
    }

    @Test
    fun aBroadFingerSlidingFromTheEdgeStillSlides() {
        warmUp()
        val alone = press(letter('p'))
        move(alone, 0f, 40f)
        rest(120)
        lift(alone)
        val slid = typed.toList()
        typed.clear()
        rest(1000)
        val first = press(letter('d'))
        rest(20)
        val edge = press(letter('p'), PAD, PAD_ACROSS)
        move(edge, 0f, 40f)
        rest(120)
        lift(edge)
        lift(first)
        assertEquals(tapped(letter('d')) + slid, typed)
    }

    @Test
    fun aQuickBroadTapAtTheEdgeKeepsItsPlaceBeforeTheNextLetter() {
        warmUp()
        val first = press(letter('d'))
        rest(20)
        val edge = press(letter('p'), PAD, PAD_ACROSS)
        rest(20)
        val next = press(letter('o'))
        rest(30)
        lift(edge)
        lift(first)
        lift(next)
        assertEquals(tapped(letter('d'), letter('p'), letter('o')), typed)
    }

    private fun brushAfter(gap: Long, lasting: Long, dx: Float = 20f) {
        warmUp()
        val key = place(letter('f'))
        tap(letter('s'))
        val first = press(letter('f'))
        rest(70)
        lift(first)
        rest(gap)
        val brush = touch(key.centerX() + dx, key.centerY() + 4f)
        rest(lasting)
        lift(brush)
    }

    @Test
    fun aBounceRightAfterLiftingIsTypedToo() {
        brushAfter(gap = 15, lasting = 18)
        assertEquals(tapped(letter('s'), letter('f'), letter('f')), typed)
    }

    @Test
    fun aFullLengthPressRightAfterLiftingIsTyped() {
        brushAfter(gap = 15, lasting = 60)
        assertEquals(3, typed.size)
    }

    @Test
    fun aShortTapWellAfterLiftingIsTyped() {
        brushAfter(gap = 100, lasting = 18)
        assertEquals(3, typed.size)
    }

    @Test
    fun aShortTapFarFromTheLiftIsTyped() {
        brushAfter(gap = 15, lasting = 18, dx = 120f)
        assertEquals(3, typed.size)
    }

    private fun guardedDuringTyping(guarded: KeyAction, major: Float, minor: Float): List<Pair<KeyAction, Int>> {
        warmUp()
        val first = press(letter('a'))
        rest(30)
        val other = press(guarded, major, minor)
        rest(60)
        lift(other)
        lift(first)
        return typed
    }

    @Test
    fun aBroadContactOnDeleteWhileALetterGoesDownDeletesNothing() {
        assertEquals(tapped(letter('a')), guardedDuringTyping(KeyAction.Delete, PAD, PAD_ACROSS))
    }

    @Test
    fun aBroadContactOnEnterWhileALetterGoesDownSendsNothing() {
        assertEquals(tapped(letter('a')), guardedDuringTyping(KeyAction.Enter, PAD, PAD_ACROSS))
    }

    @Test
    fun aFingertipRollingOntoDeleteDeletes() {
        assertEquals(tapped(letter('a'), KeyAction.Delete), guardedDuringTyping(KeyAction.Delete, TIP, TIP_ACROSS))
    }

    @Test
    fun aBroadContactHoldingDeleteWhenALetterArrivesDeletesNothing() {
        warmUp()
        val other = press(KeyAction.Delete, PAD, PAD_ACROSS)
        rest(30)
        val first = press(letter('a'))
        rest(60)
        lift(other)
        lift(first)
        assertEquals(tapped(letter('a')), typed)
    }

    @Test
    fun aBroadThumbOnDeleteAfterTypingPausesDeletes() {
        warmUp()
        tap(letter('a'))
        tap(KeyAction.Delete, PAD, PAD_ACROSS)
        assertEquals(tapped(letter('a'), KeyAction.Delete), typed)
    }

    @Test
    fun aCandidateTapWhileNothingIsTypedClicks() {
        warmUp()
        val since = stripDown()
        rest(60)
        stripUp(since)
        assertEquals(1, clicks)
    }

    @Test
    fun aTouchAboveAtTheInstantALetterGoesDownDoesNotClick() {
        warmUp()
        val first = press(letter('a'))
        rest(20)
        val since = stripDown()
        rest(60)
        stripUp(since)
        lift(first)
        assertEquals(0, clicks)
    }

    @Test
    fun aCandidateTapWhileALetterIsStillHeldLaterClicks() {
        warmUp()
        val first = press(letter('a'))
        rest(200)
        val since = stripDown()
        rest(60)
        stripUp(since)
        lift(first)
        assertEquals(1, clicks)
    }

    @Test
    fun aBroadContactAboveJustBeforeALetterDoesNotClick() {
        warmUp()
        val since = stripDown(PAD, PAD_ACROSS)
        rest(30)
        val first = press(letter('a'))
        rest(30)
        stripUp(since, PAD, PAD_ACROSS)
        lift(first)
        assertEquals(0, clicks)
    }

    @Test
    fun aCandidateTapFollowedByALetterClicks() {
        warmUp()
        val since = stripDown()
        rest(30)
        val first = press(letter('a'))
        rest(30)
        stripUp(since)
        lift(first)
        assertEquals(1, clicks)
    }

    @Test
    fun nineKeyTakesAdjacentGroupsAndDropsAPadBesideOne() {
        board = KeyboardLayout.NINE_KEY
        val two = KeyAction.Digit('2')
        val five = KeyAction.Digit('5')
        repeat(10) { tap(two) }
        rest(1000)
        typed.clear()
        val a = press(two)
        val b = press(five)
        rest(60)
        lift(a)
        lift(b)
        val c = press(two)
        val at = place(two)
        val pad = touch(at.centerX() + 30f, at.centerY() + 30f, PAD, PAD_ACROSS)
        rest(60)
        lift(c)
        lift(pad)
        assertEquals(tapped(two, five, two), typed)
    }

    @Test
    fun aCancelledGestureForgetsAWithheldTouch() {
        warmUp()
        press(letter('d'))
        rest(20)
        press(letter('p'), PAD, PAD_ACROSS)
        send(MotionEvent.ACTION_CANCEL, down.first())
        down.clear()
        rest(50)
        typed.clear()
        tap(letter('f'))
        assertEquals(tapped(letter('f')), typed)
    }

    private fun quickTapAfter(first: Char, then: Char, gap: Long, lasting: Long) {
        warmUp()
        val held = press(letter(first))
        rest(70)
        lift(held)
        rest(gap)
        val quick = press(letter(then))
        rest(lasting)
        lift(quick)
    }

    private fun everyQuickTapTypes(then: Char) {
        for (gap in longArrayOf(5, 15, 30, 50)) {
            for (lasting in longArrayOf(5, 18, 30)) {
                quickTapAfter('f', then, gap, lasting)
                assertEquals("gap $gap lasting $lasting", tapped(letter('f'), letter(then)), typed)
                rest(1000)
                typed.clear()
            }
        }
    }

    @Test
    fun aQuickTapOnTheKeyBesideTheOneJustLiftedIsTyped() = everyQuickTapTypes('g')

    @Test
    fun aQuickSecondTapOnTheSameKeyIsTyped() = everyQuickTapTypes('f')

    @Test
    fun aQuickTapJustOverTheBorderOfTheKeyJustLiftedIsTyped() {
        warmUp()
        val left = place(letter('f'))
        val right = place(letter('g'))
        val first = touch(left.right - 4f, left.centerY())
        rest(70)
        lift(first)
        rest(15)
        val quick = touch(right.left + 4f, right.centerY())
        rest(18)
        lift(quick)
        assertEquals(tapped(letter('f'), letter('g')), typed)
    }
}
