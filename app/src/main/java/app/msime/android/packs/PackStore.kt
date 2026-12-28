package app.msime.android.packs

import java.io.File
import java.io.IOException
import java.util.UUID

private const val INCOMING = ".incoming"
private const val REPLACED = ".replaced-"

class UnreadablePack(val kind: PackKind, val id: String)

class PackListing(val packs: List<Pack>, val unused: Int, val unreadable: List<UnreadablePack>)

class LegacyChoice(
    val enabled: Map<PackKind, List<String>>,
    val order: List<String>,
    val showSymbolSets: Boolean = true
)

class PackStore(private val root: File, private val renaming: ((File, File) -> Boolean)? = null) {
    internal val state = PackStates(File(root, "state.json"))

    inner class Staged internal constructor(val pack: Pack, val replaces: Boolean, private val directory: File) {
        fun commit() = synchronized(LOCK) {
            try {
                place(directory, pack.kind, pack.id) { it.decided.add(pack.key) }
            } finally {
                discard()
            }
        }

        fun discard() = synchronized(LOCK) {
            directory.deleteRecursively()
            staging.remove(directory.name)
            Unit
        }
    }

    fun stage(archive: File, fileName: String): Staged = synchronized(LOCK) {
        recover()
        val directory = incoming()
        var kept = false
        try {
            PackArchive.extract(archive, fileName, directory)
            val pack = PackManifest.read(directory)
            if (!pack.usable) refuse(PackProblem.UNSUPPORTED_KIND, pack.kind.id)
            if (reserved(pack.kind, pack.id)) refuse(PackProblem.RESERVED_ID, pack.id)
            kept = true
            Staged(pack, directory(pack.kind, pack.id).isDirectory, directory)
        } catch (error: IOException) {
            refuse(PackProblem.NOT_STORED, error.javaClass.simpleName)
        } finally {
            if (!kept) {
                directory.deleteRecursively()
                staging.remove(directory.name)
            }
        }
    }

    fun directory(kind: PackKind, id: String): File = File(kindDirectory(kind), id)

    internal fun kindDirectory(kind: PackKind): File = File(root, kind.id)

    fun listing(): PackListing = synchronized(LOCK) {
        recover()
        val packs = ArrayList<Pack>()
        var unused = 0
        val unreadable = ArrayList<UnreadablePack>()
        for (kind in PackKind.values()) {
            for (directory in packDirectories(File(root, kind.id))) {
                val pack = load(kind, directory)
                when {
                    pack == null -> unreadable.add(UnreadablePack(kind, directory.name))
                    !pack.usable -> unused++
                    else -> packs.add(pack)
                }
            }
        }
        PackListing(sorted(packs), unused, unreadable)
    }

    fun installed(kind: PackKind): List<Pack> = synchronized(LOCK) {
        recover()
        sorted(packDirectories(File(root, kind.id)).mapNotNull { load(kind, it) }.filter { it.usable })
    }

    fun enabled(kind: PackKind): List<Pack> = synchronized(LOCK) {
        val byId = installed(kind).associateBy { it.id }
        state.read().enabled[kind].orEmpty().mapNotNull(byId::get)
    }

    fun isEnabled(kind: PackKind, id: String): Boolean = synchronized(LOCK) {
        id in state.read().enabled[kind].orEmpty()
    }

    fun stamp(kind: PackKind): List<Triple<String, Long, Long>> = synchronized(LOCK) {
        state.read().enabled[kind].orEmpty().map { id ->
            val manifest = File(directory(kind, id), "plugin.toml")
            Triple(id, manifest.lastModified(), manifest.length())
        }
    }

    fun chosenSound(): String? = synchronized(LOCK) { state.read().enabled[PackKind.SOUND]?.firstOrNull() }

    fun setEnabled(kind: PackKind, id: String, on: Boolean): Boolean = synchronized(LOCK) {
        val others = state.read().enabled[kind].orEmpty() - id
        val only = kind.enabling == Enabling.ONE_AT_A_TIME
        val most = kind.enabling.mostOn
        val next = when {
            !on -> others
            only -> listOf(id)
            most != null && others.count { readable(kind, it) } >= most -> return false
            else -> others + id
        }
        state.update {
            it.enabled[kind] = next
            it.decided.add(packKey(kind, id))
            if (only) it.decided.add(kind.id)
        }
        true
    }

    fun remove(kind: PackKind, id: String): Boolean = synchronized(LOCK) {
        recover()
        val directory = directory(kind, id)
        val doomed = File(incomingRoot(), UUID.randomUUID().toString())
        doomed.parentFile?.mkdirs()
        val gone = !directory.exists() || move(directory, doomed) || directory.deleteRecursively()
        doomed.deleteRecursively()
        if (gone) {
            state.update {
                it.enabled[kind] = it.enabled[kind].orEmpty() - id
                it.order.remove(packKey(kind, id))
                it.decided.add(packKey(kind, id))
            }
        }
        gone
    }

    fun reorder(keys: List<String>): Unit = synchronized(LOCK) {
        val present = listing().packs.map { it.key }
        state.update {
            it.order.clear()
            it.order.addAll(keys.filter(present::contains).distinct())
        }
    }

    fun adopt(plugins: File, choice: LegacyChoice): Unit = synchronized(LOCK) {
        recover()
        val decided = state.read().decided
        val arrived = ArrayList<Pair<PackKind, String>>()
        for (kind in PackKind.values()) {
            for (source in packDirectories(File(plugins, kind.id))) {
                if (packKey(kind, source.name) in decided) continue
                if (!directory(kind, source.name).isDirectory) copy(source, kind)
                arrived.add(kind to source.name)
            }
        }
        state.update { record ->
            for (kind in PackKind.values().filter { it.enabling == Enabling.UP_TO_SIXTEEN }) {
                val new = arrived.filter { it.first == kind }.map { it.second }.toSet()
                val joining = choice.enabled[kind].orEmpty().filter { it in new }
                record.enabled[kind] = capped(kind, (record.enabled[kind].orEmpty() + joining).distinct())
            }
            val shown = arrived.filter { choice.showSymbolSets && it.first == PackKind.SYMBOL_SET }.map { it.second }
            record.enabled[PackKind.SYMBOL_SET] = (record.enabled[PackKind.SYMBOL_SET].orEmpty() + shown).distinct()
            val sound = choice.enabled[PackKind.SOUND].orEmpty().take(1)
            if (record.enabled[PackKind.SOUND].isNullOrEmpty() && PackKind.SOUND.id !in record.decided) {
                record.enabled[PackKind.SOUND] = sound
                if (sound.isNotEmpty()) record.decided.add(PackKind.SOUND.id)
            }
            record.order.addAll(choice.order.filter { it !in record.order })
            record.decided.addAll(arrived.map { packKey(it.first, it.second) })
        }
    }

    fun accountedFor(kind: String, id: String): Boolean = synchronized(LOCK) {
        PackKind.values().any { it.id == kind && packKey(it, id) in state.read().decided }
    }

    private fun sorted(packs: List<Pack>): List<Pack> {
        val order = state.read().order.withIndex().associate { it.value to it.index }
        return packs.sortedWith(
            compareBy({ order[it.key] ?: Int.MAX_VALUE }, { it.kind.id }, { it.name }, { it.id })
        )
    }

    internal fun packDirectories(parent: File): List<File> = parent.listFiles().orEmpty()
        .filter { it.isDirectory && !it.name.startsWith(".") }
        .sortedBy { it.name }

    internal fun load(kind: PackKind, directory: File): Pack? {
        val pack = try {
            PackManifest.read(directory)
        } catch (error: PackException) {
            return null
        } catch (error: IOException) {
            return null
        }
        val matches = pack.kind == kind && (!pack.usable || pack.id == directory.name)
        return pack.takeIf { matches }
    }

    private fun incomingRoot(): File = File(root, INCOMING)

    private fun incoming(): File {
        val directory = File(incomingRoot(), UUID.randomUUID().toString())
        staging.add(directory.name)
        return directory
    }

    internal fun <T> exclusively(action: () -> T): T = synchronized(LOCK) { action() }

    internal fun bring(source: File, names: List<String>, kind: PackKind, id: String, record: (PackState) -> Unit) {
        val directory = incoming()
        try {
            copyFiles(source, names, directory)
            place(directory, kind, id, record)
        } finally {
            directory.deleteRecursively()
            staging.remove(directory.name)
        }
    }

    private fun place(staged: File, kind: PackKind, id: String, record: (PackState) -> Unit) {
        val swapped = swapIn(staged, kind, id)
        var recorded = false
        try {
            state.update(record)
            recorded = true
        } finally {
            if (recorded) swapped.keep() else swapped.undo()
        }
    }

    private fun copy(source: File, kind: PackKind) {
        val directory = incoming()
        try {
            copyTree(source, directory)
            swapIn(directory, kind, source.name).keep()
        } finally {
            directory.deleteRecursively()
            staging.remove(directory.name)
        }
    }

    private fun move(from: File, to: File): Boolean = renaming?.invoke(from, to) ?: from.renameTo(to)

    internal fun readable(kind: PackKind, id: String): Boolean = load(kind, directory(kind, id)) != null

    private fun capped(kind: PackKind, ids: List<String>): List<String> {
        var on = 0
        val most = kind.enabling.mostOn ?: return ids
        return ids.filter { !readable(kind, it) || on++ < most }
    }

    private inner class Swapped(private val target: File, private val replaced: File) {
        fun keep() {
            replaced.deleteRecursively()
        }

        fun undo() {
            val doomed = File(incomingRoot(), UUID.randomUUID().toString())
            doomed.parentFile?.mkdirs()
            if (!move(target, doomed)) target.deleteRecursively()
            restore(replaced, target)
            doomed.deleteRecursively()
        }
    }

    private fun restore(replaced: File, target: File) {
        if (replaced.exists() && !move(replaced, target)) throw IOException("restore")
    }

    private fun swapIn(staged: File, kind: PackKind, id: String): Swapped {
        syncTree(staged)
        val target = directory(kind, id)
        val parent = File(root, kind.id)
        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("mkdir")
        val replaced = File(parent, REPLACED + id)
        if (target.exists()) {
            replaced.deleteRecursively()
            if (!move(target, replaced)) throw IOException("rename")
        }
        if (!move(staged, target)) {
            restore(replaced, target)
            throw IOException("rename")
        }
        syncDirectory(parent)
        return Swapped(target, replaced)
    }

    internal fun recover() {
        for (kind in PackKind.values()) {
            val parent = File(root, kind.id)
            for (left in parent.listFiles().orEmpty().filter { it.name.startsWith(REPLACED) }) {
                val target = File(parent, left.name.removePrefix(REPLACED))
                if (target.exists()) left.deleteRecursively() else move(left, target)
            }
        }
        for (left in incomingRoot().listFiles().orEmpty()) {
            if (left.name !in staging) left.deleteRecursively()
        }
    }

    companion object {
        private val LOCK = Any()
        private val staging = HashSet<String>()

        fun at(filesDir: File): PackStore = PackStore(File(filesDir, "packs"))
    }
}
