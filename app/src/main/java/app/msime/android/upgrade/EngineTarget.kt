package app.msime.android.upgrade

import android.content.Context
import app.msime.android.core.AssetInstaller
import app.msime.android.engine.UserImport
import app.msime.android.engine.openUserImport
import java.io.File

internal class EngineTarget(private val context: Context) : UserDataTarget {
    private var session: UserImport? = null
    private val staged = HashMap<String, Int>()
    private val builtIn = HashMap<String, Int>()

    override fun stage(file: File) {
        if (file.path in staged) return
        staged[file.path] = session().stage(file.absolutePath)
    }

    override fun importWords(words: File): Boolean = commit(words)

    override fun merge(snapshot: File): Boolean = commit(snapshot)

    override fun unplaced(words: File): Int = staged[words.path]?.coerceAtLeast(0) ?: 0

    override fun builtInNow(snapshot: File): Int = builtIn[snapshot.path] ?: 0

    override fun persist(): Boolean = session?.persist() ?: true

    override fun close() {
        session?.close()
        session = null
        staged.clear()
    }

    private fun commit(file: File): Boolean {
        stage(file)
        if ((staged[file.path] ?: -1) < 0) return false
        val known = session().commit(file.absolutePath)
        if (known >= 0) builtIn[file.path] = known
        return known >= 0
    }

    private fun session(): UserImport = session ?: checkNotNull(
        File(AssetInstaller.dictDir(context), "pinyin.msd").openUserImport(
            AssetInstaller.userDataDir(context).apply { mkdirs() }
        )
    ).also { session = it }
}
