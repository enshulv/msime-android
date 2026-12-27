package app.msime.android.data.backup

import app.msime.android.settings.SettingsTransfer
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

enum class RestoreMode { FILE, SYNC }

data class Written(val skinsLeftOut: Int = 0)

enum class BackupContent { SETTINGS, USER_WORDS, STATISTICS, CUSTOM_FILES, SKINS, DICTIONARY, MODELS }

private class Section(val content: BackupContent, val available: Boolean, val collect: (File) -> List<BackupFile>?)

enum class RestoreStep { SETTINGS, USER_DATA, STATISTICS, FILES, DICTIONARY, SKINS }

sealed interface Restore {
    class Done(
        val keptOff: List<String>,
        val failed: List<RestoreStep>,
        val copy: File,
        val refill: List<Refill>,
        val proxyIgnored: Boolean = false,
        val turnedOff: List<String> = emptyList(),
        val skins: SkinCounts = SkinCounts()
    ) : Restore

    class Rejected(val problem: ArchiveProblem) : Restore

    object WindowsBackup : Restore

    object NotStarted : Restore
}

enum class DictionaryImport { DONE, PARTIAL, NO_DICTIONARY, FAILED }

class BackupRepository(
    private val settings: SettingsTransfer,
    private val locations: BackupLocations,
    private val secrets: SecretsPort,
    private val userData: UserDataPort?,
    private val statistics: StatisticsPort?,
    private val dictionaries: DictionaryPort?,
    private val skins: SkinsPort? = null,
    private val archive: BackupArchive = BackupArchive()
) {
    @Synchronized
    fun write(target: File, includeModels: Boolean, includeSkins: Boolean = false): Written? {
        var result: Written? = null
        inScratch { staging ->
            var skinsLeftOut = 0
            val files = stage(staging, includeModels, includeSkins) { skinsLeftOut = it }
            if (files != null && archive.write(files, target)) result = Written(skinsLeftOut)
            true
        }
        return result
    }

    @Synchronized
    fun export(destination: OutputStream, includeModels: Boolean): Written? {
        var result: Written? = null
        val copied = inScratch { holder ->
            val finished = File(holder, "export.zip")
            result = write(finished, includeModels, includeSkins = true)
            if (result != null) finished.inputStream().use { it.copyTo(destination) }
            true
        }
        return result.takeIf { copied }
    }

    @Synchronized
    fun restore(source: File, mode: RestoreMode): Restore {
        var result: Restore = Restore.NotStarted
        inScratch { staging ->
            result = when (val extraction = archive.extract(source, staging)) {
                is Extraction.Rejected -> Restore.Rejected(extraction.problem)

                is Extraction.Accepted ->
                    if (extraction.hasSettings) apply(staging, mode) else Restore.WindowsBackup
            }
            true
        }
        return result
    }

    @Synchronized
    fun importDictionaries(source: File): DictionaryImport {
        var result = DictionaryImport.FAILED
        inScratch { staging ->
            val extraction = archive.extract(source, staging, dictionaryOnly = true)
            if (extraction is Extraction.Accepted) result = importFrom(staging)
            true
        }
        return result
    }

    val includesUserData: Boolean get() = userData != null

    val importsDictionaries: Boolean get() = dictionaries != null

    fun contents(includeModels: Boolean, includeSkins: Boolean = true): List<BackupContent> =
        sections(includeModels, includeSkins).filter { it.available }.map { it.content }

    fun clearUserData(): Boolean = userData?.clear() == true

    fun resetSettings(): Boolean {
        settings.reset()
        return true
    }

    private fun importFrom(staging: File): DictionaryImport {
        val files = File(staging, BackupPaths.DICTIONARY).listFiles().orEmpty().filter { it.isFile }
        return when {
            files.isEmpty() -> DictionaryImport.NO_DICTIONARY
            else -> dictionaries?.import(files.sortedBy { it.name }) ?: DictionaryImport.FAILED
        }
    }

    private fun sections(
        includeModels: Boolean,
        includeSkins: Boolean,
        skinsLeftOut: (Int) -> Unit = {}
    ): List<Section> = listOf(
        Section(BackupContent.SETTINGS, true) { staging ->
            listOf(staged(staging, BackupPaths.SETTINGS, settings.export()))
        },
        Section(BackupContent.USER_WORDS, userData != null) { staging ->
            val directory = File(staging, BackupPaths.USER_DATA).apply { mkdirs() }
            if (userData?.export(directory) == true) filesUnder(directory, BackupPaths.USER_DATA) else null
        },
        Section(BackupContent.STATISTICS, statistics != null) { staging ->
            listOfNotNull(statistics?.export()?.let { staged(staging, BackupPaths.STATISTICS, it) })
        },
        Section(BackupContent.CUSTOM_FILES, true) { customFiles() },
        Section(BackupContent.SKINS, includeSkins && skins != null) { staging ->
            val directory = File(staging, BackupPaths.SKINS).apply { mkdirs() }
            skins?.export(directory)?.let {
                skinsLeftOut(it)
                filesUnder(directory, BackupPaths.SKINS)
            }
        },
        Section(BackupContent.DICTIONARY, dictionaries != null) { staging ->
            val directory = File(staging, BackupPaths.DICTIONARY).apply { mkdirs() }
            if (dictionaries?.export(directory) == true) filesUnder(directory, BackupPaths.DICTIONARY) else null
        },
        Section(BackupContent.MODELS, includeModels) { filesUnder(locations.models, BackupPaths.MODELS) }
    )

    private fun staged(staging: File, path: String, text: String): BackupFile {
        val file = File(staging, path)
        file.writeText(text)
        return BackupFile(path, file)
    }

    private fun stage(
        staging: File,
        includeModels: Boolean,
        includeSkins: Boolean,
        skinsLeftOut: (Int) -> Unit
    ): List<BackupFile>? = sections(includeModels, includeSkins, skinsLeftOut)
        .filter { it.available }
        .flatMap { it.collect(staging) ?: return null }

    private fun customFiles(): List<BackupFile> {
        val translations = File(locations.files, BackupPaths.TRANSLATIONS)
        val single = if (translations.isFile) {
            listOf(
                BackupFile(BackupPaths.TRANSLATIONS, translations)
            )
        } else {
            emptyList()
        }
        return single + listOf(BackupPaths.SHUANGPIN, BackupPaths.HELPCODE)
            .flatMap { filesUnder(File(locations.files, it), it) }
    }

    private fun filesUnder(root: File, prefix: String): List<BackupFile> = root.walk()
        .filter { it.isFile }
        .map { BackupFile(prefix + it.relativeTo(root).invariantSeparatorsPath, it) }
        .sortedBy { it.path }
        .toList()

    private fun apply(staging: File, mode: RestoreMode): Restore {
        val copy = File(locations.files, COPY_DIRECTORY)
        if (!copyCurrent(copy)) return Restore.NotStarted
        val failed = mutableListOf<RestoreStep>()
        val keptOff = mutableListOf<String>()
        var proxyIgnored = false
        val turnedOff = mutableListOf<String>()
        fun step(which: RestoreStep, action: () -> Boolean) {
            val succeeded = try {
                action()
            } catch (e: IOException) {
                false
            }
            if (!succeeded) failed.add(which)
        }
        val restoreSkins = skins?.restorer(mode)
        var skinCounts = SkinCounts()
        step(RestoreStep.SETTINGS) {
            val text = File(staging, BackupPaths.SETTINGS).readText()
            val applied = if (mode == RestoreMode.FILE) settings.restore(text) else settings.adopt(text)
            applied?.let {
                keptOff.addAll(it.keptOff)
                proxyIgnored = it.proxyIgnored
                turnedOff.addAll(it.turnedOff)
            } != null
        }
        val snapshot = File(staging, BackupPaths.SNAPSHOT)
        if (snapshot.isFile) {
            step(RestoreStep.USER_DATA) { userData?.merge(snapshot, File(staging, BackupPaths.SEEDS)) == true }
        }
        val stats = File(staging, BackupPaths.STATISTICS)
        if (mode == RestoreMode.FILE && stats.isFile) {
            step(RestoreStep.STATISTICS) { statistics?.replace(stats.readText()) == true }
        }
        step(RestoreStep.FILES) { restoreFiles(staging, mode) }
        if (!File(staging, BackupPaths.USER_DATA).isDirectory && File(staging, BackupPaths.DICTIONARY).isDirectory) {
            step(RestoreStep.DICTIONARY) { importFrom(staging) == DictionaryImport.DONE }
        }
        if (restoreSkins != null) {
            step(RestoreStep.SKINS) {
                skinCounts = restoreSkins(
                    File(staging, BackupPaths.SKINS).takeIf { it.isDirectory },
                    RestoreStep.SETTINGS !in failed
                )
                true
            }
        }
        return Restore.Done(keptOff, failed, copy, secrets.needRefill(), proxyIgnored, turnedOff, skinCounts)
    }

    private fun restoreFiles(staging: File, mode: RestoreMode): Boolean {
        val custom = listOf(BackupPaths.SHUANGPIN, BackupPaths.HELPCODE)
            .flatMap { prefix -> filesUnder(File(staging, prefix), prefix) }
            .map { it to File(locations.files, it.path) }
        val translations = File(staging, BackupPaths.TRANSLATIONS)
        val single = if (translations.isFile) {
            listOf(
                BackupFile(BackupPaths.TRANSLATIONS, translations) to File(locations.files, BackupPaths.TRANSLATIONS)
            )
        } else {
            emptyList()
        }
        val models = filesUnder(File(staging, BackupPaths.MODELS), "").map { it to File(locations.models, it.path) }
        for ((file, target) in custom + single + models) {
            if (mode == RestoreMode.SYNC && target.exists()) continue
            replace(file.source, target)
        }
        return true
    }

    private fun replace(source: File, target: File) {
        target.parentFile?.mkdirs()
        val pending = File(target.parentFile, target.name + ".part")
        try {
            source.copyTo(pending, overwrite = true)
            Files.move(pending.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            pending.delete()
        }
    }

    private fun copyCurrent(copy: File): Boolean = try {
        copy.deleteRecursively()
        copy.mkdirs()
        File(copy, BackupPaths.SETTINGS).writeText(settings.export())
        val userDirectory = File(copy, BackupPaths.USER_DATA).apply { mkdirs() }
        val userCopied = userData?.export(userDirectory) != false
        statistics?.export()?.let { File(copy, BackupPaths.STATISTICS).writeText(it) }
        for (file in customFiles()) file.source.copyTo(File(copy, file.path), overwrite = true)
        userCopied
    } catch (e: IOException) {
        false
    }

    private fun inScratch(action: (File) -> Boolean): Boolean {
        locations.scratch.mkdirs()
        return try {
            val directory =
                Files.createTempDirectory(locations.scratch.toPath(), BackupScratch.STAGING_PREFIX).toFile()
            try {
                action(directory)
            } finally {
                directory.deleteRecursively()
            }
        } catch (e: IOException) {
            false
        }
    }

    private companion object {
        const val COPY_DIRECTORY = "backup-before-import"
    }
}
