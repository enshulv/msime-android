package app.msime.android.data.backup

import app.msime.android.core.MsimeEngine
import app.msime.android.data.DictionaryRepository
import app.msime.android.data.ImportText
import app.msime.android.data.WordKind
import app.msime.android.data.readImportText
import java.io.File
import java.util.concurrent.Executor

private const val BYTE_ORDER_MARK = "\uFEFF"

class DictionaryBackup(
    private val open: () -> MsimeEngine,
    private val wubiVersion: () -> Int,
    private val engineThread: Executor
) : DictionaryPort {
    override fun export(directory: File): Boolean {
        val texts = onWords { words -> kinds().map { (name, kind) -> name to words.export(kind) } }
        for ((name, text) in texts) {
            if (text.isNotEmpty()) File(directory, name).writeText(BYTE_ORDER_MARK + text)
        }
        return true
    }

    override fun import(files: List<File>): DictionaryImport {
        val kinds = kinds()
        val known = files.mapNotNull { file -> kinds[file.name]?.let { it to file } }
        if (known.isEmpty()) return DictionaryImport.NO_DICTIONARY
        val contents = known.mapNotNull { (kind, file) ->
            when (val read = file.inputStream().use { readImportText(it) }) {
                is ImportText.Read -> kind to read.text
                ImportText.Empty -> null
                ImportText.TooLarge -> return DictionaryImport.FAILED
            }
        }
        val results = onWords { words -> contents.map { (kind, text) -> words.import(kind, text, false) } }
        return when {
            results.any { !it.written } -> DictionaryImport.FAILED
            results.any { it.failures.isNotEmpty() } -> DictionaryImport.PARTIAL
            else -> DictionaryImport.DONE
        }
    }

    private fun kinds(): Map<String, WordKind> = mapOf(
        "quanpin.txt" to WordKind.PINYIN,
        "wubi.txt" to WordKind.entries[WordKind.WUBI86.ordinal + wubiVersion()],
        "english.txt" to WordKind.ENGLISH,
        "quick.txt" to WordKind.PHRASE
    )

    private fun <T> onWords(action: (DictionaryRepository) -> T): T = engineThread.await {
        open().use { action(DictionaryRepository(it)) }
    }
}
