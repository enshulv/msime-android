package app.msime.android.upgrade

import android.content.Context
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.data.DictionaryRepository
import app.msime.android.data.EntryPage
import app.msime.android.data.SeedRepository
import app.msime.android.data.WordKind
import app.msime.android.data.backup.await
import app.msime.android.data.backup.mainEngineThread
import app.msime.android.data.seedReplyFrom
import app.msime.android.engine.SeedImportJob
import app.msime.android.engine.SeedStatus
import app.msime.android.engine.UserImport
import app.msime.android.engine.beginSeedImport
import app.msime.android.engine.openUserImport
import app.msime.android.engine.switchSeed
import java.io.File
import java.util.concurrent.Executor

private const val MOST_UNDER_ONE_CODE = 1000
private val WUBI_VERSIONS = listOf(WordKind.WUBI86, WordKind.WUBI98, WordKind.WUBI_NEW_CENTURY)
private val CODE_TABLES = mapOf(
    "wubi" to WordKind.WUBI86,
    "wubi98" to WordKind.WUBI98,
    "wubixsj" to WordKind.WUBI_NEW_CENTURY,
    "pinyin" to WordKind.PINYIN
)

private class ReadSeed(val job: SeedImportJob, val status: Int)

internal class EngineTarget(private val context: Context, private val typing: Executor = mainEngineThread) :
    UserDataTarget {
    private val seeds = HashMap<String, ReadSeed>()
    private var session: UserImport? = null
    private var tables: MsimeEngine? = null
    private val staged = HashMap<String, Int>()
    private val builtIn = HashMap<String, Int>()

    override fun stage(file: File) {
        if (file.extension == SEED_EXTENSION) {
            read(file)
            return
        }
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

    override fun keepSwitchedOff(words: File, name: String, source: String): Boolean {
        val engine = browser()
        val repository = SeedRepository(engine)
        fun kept() = repository.sources().firstOrNull { it.format == source }
        if (kept() == null) {
            val seed = read(words)
            if (seed.status == SeedStatus.NOTHING.code) return true
            if (seed.status != SeedStatus.READY.code || !seed.job.commit(name, source)) return false
        }
        val added = kept() ?: return false
        return !added.on || engine.switchSeed(added.id, false)
    }

    private fun read(words: File): ReadSeed = seeds[words.path] ?: run {
        val job = typing.await { browser().beginSeedImport() }
        val status = seedReplyFrom(job.readText(words.readText())).status
        ReadSeed(job, status).also { seeds[words.path] = it }
    }

    override fun close() {
        seeds.values.forEach { it.job.close() }
        seeds.clear()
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
