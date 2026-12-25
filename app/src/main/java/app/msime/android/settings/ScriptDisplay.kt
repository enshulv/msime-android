package app.msime.android.settings

import android.os.Handler
import android.os.Looper
import kotlin.concurrent.thread

object ScriptDisplay {
    @Volatile
    var converter: ((String) -> String)? = null

    var loader: (() -> (String) -> String)? = null

    @Volatile
    private var loading = false

    fun prepare(ready: () -> Unit) {
        val load = loader ?: return
        if (converter != null || loading) return
        loading = true
        val main = Handler(Looper.getMainLooper())
        thread(name = "traditional-display") {
            val loaded = runCatching { load() }.getOrNull()
            converter = loaded
            loading = false
            if (loaded != null) main.post(ready)
        }
    }
}
