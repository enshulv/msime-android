package app.msime.android.service

import android.app.Activity
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

abstract class ZzTapReplay(private val part: Int) {
    private val field = Editors.direct("")
    private val harness = ServiceHarness(editor = field)
    private val view = harness.keyboardView
    private val root = harness.rootView
    private val pxPerMm = 2.625f / 0.15875f

    init {
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(root)
    }

    private fun layOut() {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.AT_MOST)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        harness.candidateStrip.draw(Canvas())
    }

    private fun hidden(owner: Any, name: String) =
        owner.javaClass.getDeclaredField(name).also { it.isAccessible = true }.get(owner)

    private fun place(child: View): Pair<Float, Float> {
        var x = 0f
        var y = 0f
        var at: View = child
        while (at !== root) {
            x += at.left
            y += at.top
            at = at.parent as View
        }
        return x to y
    }

    private fun letter(char: Char): RectF {
        val rows = (hidden(view, "rows") as List<*>).map { it as List<*> }
        val wanted = KeyAction.Letter(char)
        val row = rows.indexOfFirst { line -> line.any { (it as KeyboardLayouts.Key).action == wanted } }
        val column = rows[row].indexOfFirst { (it as KeyboardLayouts.Key).action == wanted }
        return ((hidden(view, "keyRects") as List<*>)[row] as List<*>)[column] as RectF
    }

    private fun send(action: Int, down: Long, x: Float, y: Float) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        root.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun rest(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)

    private fun touch(x: Float, y: Float, endX: Float, endY: Float, hold: Long) {
        val down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, down, x, y)
        rest(hold / 2)
        send(MotionEvent.ACTION_MOVE, down, endX, endY)
        rest(hold - hold / 2)
        send(MotionEvent.ACTION_UP, down, endX, endY)
    }

    private fun centre(char: Char): Pair<Float, Float> {
        val face = letter(char)
        val (left, top) = place(view)
        return left + face.centerX() to top + face.centerY()
    }

    private fun compose() {
        var guard = 0
        while (harness.engine.raw().isNotEmpty() && guard++ < 20) harness.press(KeyAction.Delete)
        rest(1000)
        layOut()
        "ni".forEach {
            val (x, y) = centre(it)
            touch(x, y, x, y, 60)
            rest(60)
        }
        layOut()
    }

    @Test
    fun replay() {
        val samples = javaClass.getResource("/zz-taps.tsv")!!.readText(Charsets.UTF_8).trim().lines()
            .map { it.split('\t') }
            .filterIndexed { index, _ -> index % 4 == part }
        val counts = sortedMapOf<String, Int>()
        fun count(name: String) = counts.merge(name, 1, Int::plus)
        val density = root.resources.displayMetrics.density
        for (sample in samples) {
            val kind = sample[0]
            val posture = sample[1]
            val key = sample[3]
            val dx = sample[4].toFloat() * pxPerMm
            val dy = sample[5].toFloat() * pxPerMm
            val mx = sample[6].toFloat() * pxPerMm
            val my = sample[7].toFloat() * pxPerMm
            val hold = sample[8].toLong()
            val delay = sample[9].toLong()
            compose()
            val before = harness.engine.raw()
            val textBefore = harness.screen
            val x: Float
            val y: Float
            if (kind == "C") {
                @Suppress("UNCHECKED_CAST")
                val slots = hidden(harness.candidateStrip, "slots") as List<Pair<Int, RectF>>
                val cell = slots[key.last().digitToInt() - 1].second
                val (left, top) = place(harness.candidateStrip)
                x = left + cell.centerX() + dx
                y = top + harness.candidateStrip.height / 2f - 3 * density + dy
            } else {
                val (cx, cy) = centre(key[0])
                x = cx + dx
                y = cy + dy
            }
            rest(delay - 60)
            touch(x, y, x + mx, y + my, hold)
            val after = harness.engine.raw()
            val outcome = when {
                after.length == before.length + 1 && after.startsWith(before) -> "letter"
                after == before && harness.screen == textBefore -> "nothing"
                else -> "picked"
            }
            count("$kind all $outcome")
            if (kind == "L" && outcome != "letter") {
                count("Lx $outcome delay=$delay above=${(centre(key[0]).second - y) / density} key=$key")
            }
            if (kind == "C" && outcome == "nothing") {
                val (left, top) = place(harness.candidateStrip)
                val where = when {
                    y < top -> "above-strip"
                    x - left >= harness.candidateStrip.width - 47 * density -> "expand-button"
                    x < 0 || x >= root.width -> "off-screen"
                    else -> "on-strip"
                }
                count("C nothing where=$where")
            }
            count("$kind one-thumb=${"单拇指" in posture} $outcome")
            if (kind == "C") count("C after<250ms=${delay < 250} $outcome")
        }
        java.io.File("build/zz-taps-$part.txt").writeText(
            counts.entries.joinToString("\n") {
                "${it.key}: ${it.value}"
            }
        )
        println(counts.entries.joinToString("\n", "TAPS\n") { "TAPS ${it.key}: ${it.value}" })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h914dp-420dpi")
class ZzTapReplay0Test : ZzTapReplay(0)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h914dp-420dpi")
class ZzTapReplay1Test : ZzTapReplay(1)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h914dp-420dpi")
class ZzTapReplay2Test : ZzTapReplay(2)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h914dp-420dpi")
class ZzTapReplay3Test : ZzTapReplay(3)
