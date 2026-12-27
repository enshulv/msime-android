package app.msime.android.upgrade

import android.content.Context
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.data.DictionaryRepository
import app.msime.android.data.EntryPage
import app.msime.android.data.WordKind
import app.msime.android.engine.UserImport
import app.msime.android.engine.openUserImport
import java.io.File

private const val MOST_UNDER_ONE_CODE = 1000
private val WUBI_VERSIONS = listOf(WordKind.WUBI86, WordKind.WUBI98, WordKind.WUBI_NEW_CENTURY)
private val CODE_TABLES = mapOf(
    "wubi" to WordKind.WUBI86,
    "wubi98" to WordKind.WUBI98,
    "wubixsj" to WordKind.WUBI_NEW_CENTURY,
    "pinyin" to WordKind.PINYIN
)

internal class EngineTarget(private val context: Context) : UserDataTarget {
    private var session: UserImport? = null
    private var tables: MsimeEngine? = null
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

    override fun inCodeTable(dictionary: String, code: String, word: String): Boolean {
        val kind = CODE_TABLES[dictionary] ?: return false
        val engine = browser()
        val version = WUBI_VERSIONS.indexOf(kind)
        if (version >= 0 && !BundledDictionaries.loadWubi(engine, context, version)) return false
        val listed = DictionaryRepository(engine).entries(kind).page(code, 0, MOST_UNDER_ONE_CODE)
        return listed is EntryPage.Found && listed.entries.any { it.key == code && it.text == word }
    }

    override fun close() {
        tables?.close()
        tables = null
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

    private fun browser(): MsimeEngine = tables ?: MsimeEngine().also {
        BundledDictionaries.open(it, context)
        tables = it
    }

    private fun session(): UserImport = session ?: checkNotNull(
        File(AssetInstaller.dictDir(context), "pinyin.msd").openUserImport(
            AssetInstaller.userDataDir(context).apply { mkdirs() }
        )
    ).also { session = it }
}
