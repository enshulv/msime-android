import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import java.io.File

object Inj2 {
    @JvmStatic
    fun main(args: Array<String>) {
        if (args[0] != "-") {
            play(args[0])
            return
        }
        while (true) {
            val path = readlnOrNull()
            if (path.isNullOrEmpty()) return
            play(path)
            System.out.flush()
        }
    }

    private fun play(path: String) {
        val manager = Class.forName("android.hardware.input.InputManagerGlobal")
        val input = manager.getMethod("getInstance").invoke(null)
        val inject = manager.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
        val down = LinkedHashMap<Int, List<Float>>()
        val start = SystemClock.uptimeMillis() + 100
        var downTime = 0L
        var maxLate = 0L
        var failed = 0
        for (line in File(path).readLines()) {
            val parts = line.trim().split(" ")
            val due = start + parts[0].toLong()
            val wait = due - SystemClock.uptimeMillis()
            if (wait > 0) Thread.sleep(wait)
            val now = SystemClock.uptimeMillis()
            maxLate = maxOf(maxLate, now - due)
            val kind = parts[1]
            val id = parts[2].toInt()
            if (kind == "D" && down.isEmpty()) downTime = now
            down[id] = parts.subList(3, 8).map(String::toFloat)
            val index = down.keys.indexOf(id)
            val properties = down.keys.map { pointer ->
                MotionEvent.PointerProperties().also {
                    it.id = pointer
                    it.toolType = MotionEvent.TOOL_TYPE_FINGER
                }
            }.toTypedArray()
            val coordinates = down.values.map { (x, y, major, minor, orientation) ->
                MotionEvent.PointerCoords().also {
                    it.x = x
                    it.y = y
                    it.pressure = 1f
                    it.size = minOf(1f, major / 1080f)
                    it.touchMajor = major
                    it.touchMinor = minor
                    it.toolMajor = major
                    it.toolMinor = minor
                    it.orientation = orientation - (Math.PI / 2).toFloat()
                }
            }.toTypedArray()
            val shifted = index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
            val action = when {
                kind == "M" -> MotionEvent.ACTION_MOVE
                kind == "D" && down.size == 1 -> MotionEvent.ACTION_DOWN
                kind == "D" -> MotionEvent.ACTION_POINTER_DOWN or shifted
                down.size == 1 -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_POINTER_UP or shifted
            }
            val event = MotionEvent.obtain(
                downTime, now, action, down.size, properties, coordinates, 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_TOUCHSCREEN, 0
            )
            if (inject.invoke(input, event, 0) != true) failed++
            if (kind == "U") down.remove(id)
        }
        println("done maxLate=$maxLate fail=$failed")
    }
}
