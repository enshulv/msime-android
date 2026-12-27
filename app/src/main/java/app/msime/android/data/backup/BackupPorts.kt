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

data class PackCounts(val skipped: Int = 0, val kept: Int = 0, val off: Int = 0)

interface PacksPort {
    fun export(directory: File, room: Long): Int

    fun restore(directory: File, customHelpcode: File): PackCounts
}

interface PacksSource {
    val packs: PacksPort
}

data class ModelCounts(
    val failed: Int = 0,
    val noSpace: Int = 0,
    val unknown: Int = 0,
    val busy: Int = 0,
    val unlisted: Boolean = false
) {
    operator fun plus(other: ModelCounts) = ModelCounts(
        failed + other.failed,
        noSpace + other.noSpace,
        unknown + other.unknown,
        busy + other.busy,
        unlisted || other.unlisted
    )
}

fun interface ModelsPort {
    fun restore(directory: File): ModelCounts
}

data class Refill(val id: String, val host: String?)

fun interface SecretsPort {
    fun needRefill(): List<Refill>
}

class BackupLocations(val files: File, val scratch: File)
