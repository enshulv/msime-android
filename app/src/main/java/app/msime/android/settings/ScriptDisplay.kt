package app.msime.android.settings

import android.os.Handler
import android.os.Looper
import kotlin.concurrent.thread

object ScriptDisplay {
    @Volatile
    var converter: ((String) -> String)? = null

    var loader: (() -> (String) -> String)? = null

    private const val REMEMBERED = 8192
    private val settled = HashSet<String>()
    private var settledBy: ((String) -> String)? = null

    fun shown(text: String): String {
        val convert = converter ?: return text
        synchronized(settled) {
            if (settledBy !== convert || settled.size > REMEMBERED) settled.clear()
            settledBy = convert
            if (text in settled) return text
        }
        val result = runCatching { convert(text) }.getOrDefault(text)
        synchronized(settled) { settled.add(result) }
        return result
    }

    private val waiting = mutableListOf<() -> Unit>()
    private var loading = false

    fun prepare(ready: () -> Unit) {
        val load = loader ?: return
        synchronized(waiting) {
            if (converter != null) return
            waiting += ready
            if (loading) return
            loading = true
        }
        val main = Handler(Looper.getMainLooper())
        thread(name = "traditional-display") {
            val loaded = runCatching { load() }.getOrNull()
            val pending = synchronized(waiting) {
                converter = loaded
                loading = false
                waiting.toList().also { waiting.clear() }
            }
            if (loaded != null) main.post { pending.forEach { it() } }
        }
    }
}
