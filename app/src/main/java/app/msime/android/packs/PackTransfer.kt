package app.msime.android.packs

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Locale

private const val CARRIED_STATE = "state.json"
private const val COMPARED = 64 * 1024

class KeptHelpcode(val id: String, val carried: File, val here: File)

class PackArrivals(val skipped: Int, val kept: Int, val leftOff: Int, val keptHelpcodes: List<KeptHelpcode>)

private enum class Turn { ON, NO_ROOM, AS_IS }

private class Carried(val kind: PackKind, val directory: File, val names: List<String>) {
    val id: String = directory.name
    val key: String = packKey(kind, id)
    val size: Long get() = names.sumOf { File(directory, it).length() }
}

fun PackStore.copyTo(target: File, room: Long): Int = exclusively {
    recover()
    var used = 0L
    var leftOut = 0
    val copied = HashSet<String>()
    for (kind in PackKind.values()) {
        val named = HashSet<String>()
        for (directory in packDirectories(kindDirectory(kind))) {
            if (reserved(kind, directory.name)) continue
            val folded = directory.name.lowercase(Locale.ROOT)
            val pack = if (folded !in named && nameable(directory.name)) carried(kind, directory) else null
            val size = pack?.size ?: 0L
            val destination = File(File(target, kind.id), directory.name)
            if (pack != null && size <= room - used && copied(pack, destination)) {
                used += size
                copied.add(pack.key)
                named.add(folded)
            } else {
                leftOut++
            }
        }
    }
    if (copied.isNotEmpty()) writeState(File(target, CARRIED_STATE), copied)
    leftOut
}

fun PackStore.restoreFrom(source: File): PackArrivals = exclusively {
    recover()
    Restoring(this, PackStates(File(source, CARRIED_STATE)).read()).restore(source)
}

private fun PackStore.writeState(file: File, keys: Set<String>) {
    val here = state.read()
    PackStates(file).update { record ->
        for ((kind, ids) in here.enabled) record.enabled[kind] = ids.filter { packKey(kind, it) in keys }
        record.order.addAll(here.order.filter { it in keys })
    }
}

private fun nameable(name: String): Boolean = '\\' !in name && ':' !in name

private fun copied(pack: Carried, destination: File): Boolean = try {
    copyFiles(pack.directory, pack.names, destination)
    true
} catch (error: IOException) {
    destination.deleteRecursively()
    false
}

internal fun copyFiles(source: File, names: List<String>, destination: File) {
    if (!destination.isDirectory && !destination.mkdirs()) throw IOException("mkdir")
    for (name in names) {
        val copy = File(destination, name)
        copy.parentFile?.mkdirs()
        File(source, name).copyTo(copy)
    }
}

private fun visibleFiles(directory: File, prefix: String = ""): List<String>? {
    val found = directory.listFiles() ?: return null
    return found.filterNot {
        it.name.startsWith(".") || Files.isSymbolicLink(it.toPath())
    }.sortedBy { it.name }.flatMap {
        if (it.isDirectory) visibleFiles(it, "$prefix${it.name}/") ?: return null else listOf(prefix + it.name)
    }
}

private fun fits(directory: File, names: List<String>): Boolean {
    val sizes = names.map { File(directory, it).length() }
    val plain = names.all(::nameable)
    val distinct = names.map { it.lowercase() }.toSet().size == names.size
    return plain && distinct && names.size <= MOST_ENTRIES && sizes.all { it <= LARGEST_FILE } &&
        sizes.sum() <= LARGEST_TOTAL
}

private fun PackStore.carried(kind: PackKind, directory: File): Carried? {
    val names = visibleFiles(directory) ?: return null
    if (!fits(directory, names) || load(kind, directory) == null) return null
    return Carried(kind, directory, names)
}

private fun sameContent(pack: Carried, here: File): Boolean = holds(here, pack.directory, pack.names)

private fun holds(here: File, source: File, names: List<String>): Boolean =
    visibleFiles(here) == names && names.all { sameBytes(File(source, it), File(here, it)) }

fun nothingLostKeeping(here: File, other: File): Boolean {
    val names = visibleFiles(other) ?: return false
    return names.isEmpty() || holds(here, other, names)
}

fun sameBytes(first: File, second: File): Boolean {
    if (first.length() != second.length()) return false
    return try {
        first.inputStream().buffered(COMPARED).use { one ->
            second.inputStream().buffered(COMPARED).use { other ->
                var same = true
                while (same) {
                    val byte = one.read()
                    same = byte == other.read()
                    if (byte == -1) break
                }
                same
            }
        }
    } catch (error: IOException) {
        false
    }
}

private class Restoring(private val store: PackStore, private val from: PackState) {
    private var skipped = 0
    private var kept = 0
    private var leftOff = 0
    private val keptHelpcodes = ArrayList<KeptHelpcode>()
    private val arrived = HashSet<String>()
    private val shownHere: List<String> = (store.listing().packs.map { it.key } + store.state.read().order).distinct()
    private val carriedOrder = from.order.distinct()

    fun restore(source: File): PackArrivals {
        for (parent in source.listFiles().orEmpty().filter { it.isDirectory }.sortedBy { it.name }) {
            val kind = PackKind.of(parent.name)
            val directories = parent.listFiles().orEmpty().filter { it.isDirectory }
            if (kind == null) {
                skipped += directories.size
                continue
            }
            val enabled = from.enabled[kind].orEmpty()
            val inOrder = directories.sortedWith(
                compareBy({ enabled.indexOf(it.name).takeIf { at -> at >= 0 } ?: Int.MAX_VALUE }, { it.name })
            )
            for (directory in inOrder) take(kind, directory)
        }
        return PackArrivals(skipped, kept, leftOff, keptHelpcodes)
    }

    private fun take(kind: PackKind, directory: File) {
        val id = directory.name
        val allowed = !id.startsWith(".") && !reserved(kind, id)
        val pack = if (allowed) store.carried(kind, directory) else null
        if (pack == null) {
            skipped++
            return
        }
        val here = store.directory(kind, id)
        if (!here.exists()) {
            put(pack)
        } else if (!sameContent(pack, here)) {
            kept++
            if (kind == PackKind.HELPCODE) keepHelpcode(pack, here)
        }
    }

    private fun put(pack: Carried) {
        val turn = turnFor(pack)
        try {
            store.bring(pack.directory, pack.names, pack.kind, pack.id) { record ->
                record.decided.add(pack.key)
                if (turn == Turn.ON) enable(record, pack)
                arrange(record, pack)
            }
            arrived.add(pack.key)
            if (turn == Turn.NO_ROOM) leftOff++
        } catch (error: IOException) {
            skipped++
        }
    }

    private fun turnFor(pack: Carried): Turn {
        if (pack.id !in from.enabled[pack.kind].orEmpty()) return Turn.AS_IS
        val here = store.state.read()
        val others = here.enabled[pack.kind].orEmpty() - pack.id
        val most = pack.kind.enabling.mostOn
        return when {
            pack.kind.enabling == Enabling.ONE_AT_A_TIME ->
                if (others.isEmpty() && PackKind.SOUND.id !in here.decided) Turn.ON else Turn.AS_IS

            most != null && others.count { store.readable(pack.kind, it) } >= most -> Turn.NO_ROOM

            else -> Turn.ON
        }
    }

    private fun enable(record: PackState, pack: Carried) {
        record.enabled[pack.kind] = (record.enabled[pack.kind].orEmpty() - pack.id) + pack.id
        if (pack.kind == PackKind.SOUND) record.decided.add(PackKind.SOUND.id)
    }

    private fun arrange(record: PackState, pack: Carried) {
        if (pack.key !in carriedOrder) return
        val coming = carriedOrder.filter { it == pack.key || it in arrived }
        val before = shownHere.filterNot { it in coming }
        record.order.clear()
        record.order.addAll(before + coming)
    }

    private fun keepHelpcode(pack: Carried, here: File) {
        val carried = table(pack.kind, pack.directory)
        val local = table(pack.kind, here)
        if (carried != null && local != null) keptHelpcodes.add(KeptHelpcode(pack.id, carried, local))
    }

    private fun table(kind: PackKind, directory: File): File? {
        val content = store.load(kind, directory)?.content as? PackContent.Helpcode ?: return null
        return File(directory, content.table)
    }
}
