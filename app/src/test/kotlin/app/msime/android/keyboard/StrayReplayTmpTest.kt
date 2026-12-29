package app.msime.android.keyboard

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import java.io.File
import java.time.Duration
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class StrayReplayTmpTest {
    private class Touch(val f: List<String>) {
        val at = f[1].toLong()
        val hold = f[2].toLong()
        val x = f[3].toFloat()
        val y = f[4].toFloat()
        val ux = f[5].toFloat()
        val uy = f[6].toFloat()
        val major = f[7].toFloat()
        val minor = f[8].toFloat()
        val ghost = f[9] != "-"
    }

    private class Step(val time: Long, val down: Boolean, val move: Boolean, val id: Int, val touch: Touch)

    private val out = StringBuilder()

    private inner class Rig(layoutOf: KeyboardLayout) {
        val typed = StringBuilder()
        val app = RuntimeEnvironment.getApplication()
        val keyboard = KeyboardView(app).apply {
            setLayout(layoutOf)
            setListener(object : KeyboardView.Listener {
                override fun onKey(key: KeyboardLayouts.Key, action: Int) {
                    typed.append(key.action.toString().filterNot { it == ' ' }).append(':').append(action).append(';')
                }

                override fun onHeightChanged() = Unit
            })
            measure(
                View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            layout(0, 0, measuredWidth, measuredHeight)
        }
        val strip = TopStripFrame(app).apply {
            val child = View(app)
            child.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_UP) typed.append("strip;")
                true
            }
            addView(child)
            below = keyboard
            measure(
                View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(STRIP, View.MeasureSpec.EXACTLY)
            )
            layout(0, 0, 411, STRIP)
        }

        fun play(touches: List<Touch>): String {
            typed.setLength(0)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000))
            val start = SystemClock.uptimeMillis()
            val busy = HashMap<Int, Long>()
            val steps = ArrayList<Step>()
            for (t in touches) {
                var id = 0
                while ((busy[id] ?: -1L) >= t.at) id++
                busy[id] = t.at + t.hold
                steps.add(Step(t.at, true, false, id, t))
                if (t.ux != t.x || t.uy != t.y) steps.add(Step(t.at + t.hold * 8 / 10, false, true, id, t))
                steps.add(Step(t.at + t.hold, false, false, id, t))
            }
            steps.sortWith(compareBy<Step> { it.time }.thenBy { if (it.down) 1 else 0 })
            val above = LinkedHashMap<Int, Step>()
            val held = LinkedHashMap<Int, FloatArray>()
            val stripDown = HashMap<Int, Long>()
            for (s in steps) {
                val wait = start + s.time - SystemClock.uptimeMillis()
                if (wait > 0) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(wait))
                val t = s.touch
                val now = SystemClock.uptimeMillis()
                if (s.down && t.y < 0 || s.id in stripDown) {
                    val action = when {
                        s.down -> MotionEvent.ACTION_DOWN
                        s.move -> MotionEvent.ACTION_MOVE
                        else -> MotionEvent.ACTION_UP
                    }
                    if (s.down) stripDown[s.id] = now
                    send(
                        strip,
                        action,
                        stripDown.getValue(s.id),
                        now,
                        listOf(s.id to floatArrayOf(t.x, t.y + STRIP, t.major, t.minor))
                    )
                    if (!s.down && !s.move) stripDown.remove(s.id)
                    continue
                }
                if (s.down) {
                    held[s.id] = floatArrayOf(t.x, t.y, t.major, t.minor)
                    val index = held.keys.indexOf(s.id)
                    val action = if (held.size == 1) {
                        MotionEvent.ACTION_DOWN
                    } else {
                        MotionEvent.ACTION_POINTER_DOWN or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                    }
                    send(keyboard, action, start, now, held.toList())
                    continue
                }
                val point = held[s.id] ?: continue
                point[0] = t.ux
                point[1] = t.uy
                val index = held.keys.indexOf(s.id)
                if (s.move) {
                    send(keyboard, MotionEvent.ACTION_MOVE, start, now, held.toList())
                } else {
                    val action = if (held.size == 1) {
                        MotionEvent.ACTION_UP
                    } else {
                        MotionEvent.ACTION_POINTER_UP or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                    }
                    send(keyboard, action, start, now, held.toList())
                    held.remove(s.id)
                }
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            return typed.toString()
        }

        private fun send(view: View, action: Int, down: Long, now: Long, pointers: List<Pair<Int, FloatArray>>) {
            val properties = pointers.map { (id, _) -> MotionEvent.PointerProperties().also { it.id = id } }
            val coordinates = pointers.map { (_, p) ->
                MotionEvent.PointerCoords().also {
                    it.x = p[0]
                    it.y = p[1]
                    it.touchMajor = p[2]
                    it.touchMinor = p[3]
                }
            }
            val event = MotionEvent.obtain(
                down, now, action, pointers.size, properties.toTypedArray(), coordinates.toTypedArray(),
                0, 0, 1f, 1f, 0, 0, 0, 0
            )
            view.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun replay() {
        val sets = (System.getenv("STRAY_SETS") ?: File("src/test/resources/stray-replay/sets").readText()).trim()
        for (name in sets.split(" ")) {
            val cases = ArrayList<Pair<String, MutableList<Touch>>>()
            File("src/test/resources/stray-replay/$name.txt").forEachLine { line ->
                if (line.startsWith("C ")) {
                    cases.add(line.substring(2) to ArrayList())
                } else if (line.startsWith("T ")) {
                    cases.last().second.add(Touch(line.split(" ")))
                }
            }
            val layout = if ("nine" in name) KeyboardLayout.NINE_KEY else KeyboardLayout.QWERTY
            var profile = ""
            var clean = Rig(layout)
            var dirty = Rig(layout)
            cases.forEachIndexed { i, (who, touches) ->
                if (who != profile) {
                    profile = who
                    clean = Rig(layout)
                    dirty = Rig(layout)
                }
                val a = clean.play(touches.filterNot { it.ghost })
                val kinds = touches.filter { it.ghost }.map { it.f[9] }
                val b = if (kinds.isEmpty()) "=" else dirty.play(touches).let { if (it == a) "=" else it }
                if (b == "=" && kinds.isNotEmpty()) Unit
                out.append(
                    "$name\t$i\t$who\t${kinds.joinToString(
                        ","
                    )}\t${a.hashCode()}\t${if (kinds.isEmpty()) {
                        ""
                    } else if (b == "=") {
                        "same"
                    } else {
                        "changed"
                    }}\n"
                )
            }
        }
        File("build/stray-replay.tsv").writeText(out.toString())
    }

    private companion object {
        const val STRIP = 46
    }
}
