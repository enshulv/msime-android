package app.msime.android.ime

import android.content.ComponentCallbacks2
import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryPressureTest {
    private var told = 0
    private val watch = MemoryPressure { told++ }

    @Test
    fun hidingTheKeyboardIsNotMemoryPressure() {
        watch.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)

        assertEquals(0, told)
    }

    @Test
    fun runningShortOrBeingBackgroundedIs() {
        watch.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        watch.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        watch.onLowMemory()

        assertEquals(3, told)
    }
}
