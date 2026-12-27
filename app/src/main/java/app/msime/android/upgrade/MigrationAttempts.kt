package app.msime.android.upgrade

import android.content.SharedPreferences
import java.io.File

private const val DEATHS = "deaths_"
private const val SKIPPED = "skipped_"
private const val DEADLY = 3
private const val SEEN_BUILD = "attempts_build"

internal class MigrationAttempts(private val state: SharedPreferences, private val inFlight: File) {
    fun newBuild(build: Long): Boolean {
        if (state.getLong(SEEN_BUILD, build) != build) return true
        if (!state.contains(SEEN_BUILD)) state.edit().putLong(SEEN_BUILD, build).commit()
        return false
    }

    fun forgiveAll(build: Long) {
        val editor = state.edit()
        for (key in state.all.keys) {
            if (key.startsWith(DEATHS) || key.startsWith(SKIPPED)) editor.remove(key)
        }
        editor.putLong(SEEN_BUILD, build).commit()
        leave()
    }

    fun resume() {
        if (!inFlight.isFile) return
        val piece = inFlight.readText()
        if (piece.isNotEmpty()) state.edit().putInt(DEATHS + piece, deaths(piece) + 1).commit()
        leave()
    }

    fun deadly(piece: String): Boolean = deaths(piece) >= DEADLY

    fun enter(piece: String) {
        inFlight.parentFile?.mkdirs()
        inFlight.writeText(piece)
    }

    fun leave() {
        inFlight.delete()
    }

    fun skip(piece: String, records: Int) {
        state.edit().putInt(SKIPPED + piece, records).commit()
    }

    fun skippedRecords(): Int = skipped().sumOf { state.getInt(it, 0) }

    fun skippedKinds(): Set<String> = skipped().mapTo(HashSet()) { it.removePrefix(SKIPPED).substringBefore(':') }

    fun forget(kind: String) {
        val editor = state.edit()
        for (key in state.all.keys) {
            if (key.startsWith("$DEATHS$kind:") || key.startsWith("$SKIPPED$kind:")) editor.remove(key)
        }
        editor.commit()
    }

    private fun skipped(): List<String> = state.all.keys.filter { it.startsWith(SKIPPED) }

    private fun deaths(piece: String): Int = state.getInt(DEATHS + piece, 0)
}
