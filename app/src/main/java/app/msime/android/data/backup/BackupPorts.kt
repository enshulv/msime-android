package app.msime.android.data.backup

import java.io.File

interface UserDataPort {
    fun clear(): Boolean

    fun export(directory: File): Boolean

    fun merge(snapshot: File, seeds: File): Boolean
}

interface StatisticsPort {
    fun export(): String?

    fun replace(text: String): Boolean
}

interface DictionaryPort {
    fun export(directory: File): Boolean

    fun import(files: List<File>): DictionaryImport
}

data class SkinCounts(val failed: Int = 0, val full: Int = 0)

interface SkinsPort {
    fun export(directory: File): Int?

    fun restorer(mode: RestoreMode): (File?, Boolean) -> SkinCounts
}

interface SkinsSource {
    val skins: SkinsPort
}

data class Refill(val id: String, val host: String?)

fun interface SecretsPort {
    fun needRefill(): List<Refill>
}

class BackupLocations(val files: File, val models: File, val scratch: File)
