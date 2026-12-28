package app.msime.android.upgrade

import java.io.File
import java.util.UUID

private const val LINES_AT_ONCE = 200
private const val RECORDS_AT_ONCE = 200

internal class UpgradeScratch(cache: File) {
    val directory = File(cache, "upgrade/" + UUID.randomUUID())

    fun clear() {
        directory.deleteRecursively()
    }

    fun create() {
        directory.mkdirs()
    }

    private fun output(name: String, content: String): File {
        create()
        return File(directory, name).apply { writeText(content) }
    }

    fun wordLists(name: String, ranked: List<String>): List<File> = pieces(ranked).mapIndexed { index, lines ->
        output("$name$index.tsv", lines.joinToString("") { it + "\n" })
    }

    fun snapshots(name: String, records: List<String>): List<File> =
        records.chunked(RECORDS_AT_ONCE).mapIndexed { index, piece ->
            output("$name$index.snapshot", snapshotText(piece))
        }

    private fun pieces(ranked: List<String>): List<List<String>> {
        val pieces = ArrayList<ArrayList<String>>()
        for (lines in ranked.groupBy { it.substringBefore('\t') }.values) {
            if (pieces.isEmpty() || pieces.last().size + lines.size > LINES_AT_ONCE) pieces.add(ArrayList())
            pieces.last().addAll(lines)
        }
        return pieces
    }

    fun mergeStep(file: File): Step = Step(file, lines(file)) { it.merge(file) }

    fun lines(file: File): Int = file.useLines { lines -> lines.count { it.isNotEmpty() } }

    fun merging(category: Category, name: String, records: List<String>): Prepared {
        val files = snapshots(name, records)
        if (files.isEmpty()) return nothingToApply(category)
        return Prepared(category, files.map(::mergeStep)) { it.persist() }
    }
}
