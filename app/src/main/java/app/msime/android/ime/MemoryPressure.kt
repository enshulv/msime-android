package app.msime.android.ime

import android.content.ComponentCallbacks2
import android.content.res.Configuration

class MemoryPressure(private val tight: () -> Unit) : ComponentCallbacks2 {
    override fun onTrimMemory(level: Int) {
        val runningShort = level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        if (runningShort || level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) tight()
    }

    override fun onLowMemory() = tight()

    override fun onConfigurationChanged(newConfig: Configuration) = Unit
}
