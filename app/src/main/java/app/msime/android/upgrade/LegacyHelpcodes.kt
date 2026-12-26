package app.msime.android.upgrade

import java.io.File

internal fun copyHelpcodes(sources: List<File>, target: File) {
    for (table in sources.flatMap { it.listFiles().orEmpty().toList() }) {
        if (!table.isFile || table.extension != "txt") continue
        val destination = File(target, table.name)
        if (destination.exists()) continue
        copyWhole(table, destination)
    }
}

internal fun copyWhole(source: File, destination: File) {
    writeWholeDurably(destination, source.readBytes())
}
