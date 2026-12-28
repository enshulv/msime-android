package app.msime.android.upgrade

import app.msime.android.data.custom.HelpcodeLibrary
import app.msime.android.data.custom.helpcodeTables
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.settings.CustomSchemeChoice
import java.io.File

internal fun copyHelpcodes(sources: List<File>, library: HelpcodeLibrary) {
    for (table in sources.flatMap { it.listFiles().orEmpty().toList() }) {
        if (!table.isFile || table.extension != "txt") continue
        library.adopt(table.nameWithoutExtension, table.readBytes()) { to, bytes -> writeWholeDurably(to, bytes) }
    }
}

internal fun dropSpareHelpcodeCopies(files: File, loose: List<File>, inUse: Set<String>) {
    val library = helpcodeTables(files)
    val store = PackStore.at(files)
    for (pack in store.installed(PackKind.HELPCODE)) {
        val table = storedTable(store, pack)
        val wanted = CustomSchemeChoice.PREFIX + pack.id in inUse || loose.any { File(it, "${pack.id}.txt").isFile }
        if (!wanted && library.export(pack.id)?.contentEquals(table) == true) library.delete(pack.id)
    }
}

internal fun copyWhole(source: File, destination: File) {
    writeWholeDurably(destination, source.readBytes())
}
