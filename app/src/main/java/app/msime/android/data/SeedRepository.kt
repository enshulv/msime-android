/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import android.content.Context
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.SeedImportJob
import app.msime.android.engine.beginSeedImport
import app.msime.android.engine.browseSeed
import app.msime.android.engine.deleteSeed
import app.msime.android.engine.deleteWord
import app.msime.android.engine.forgetSeedPack
import app.msime.android.engine.listSeedSources
import app.msime.android.engine.releaseSwitchedOffSeeds
import app.msime.android.engine.renameSeed
import app.msime.android.engine.saveSeedWord
import app.msime.android.engine.seedPackDue
import app.msime.android.engine.seedSources
import app.msime.android.engine.switchSeed

private const val LONGEST_SOURCE_NAME = 80
private const val SOURCE_FIELDS = 5

data class SeedSource(val id: String, val on: Boolean, val count: Int, val format: String, val name: String) {
    val read: Boolean get() = count >= 0
}

fun seedSourcesFrom(reply: String): List<SeedSource> = reply.split('\n').filter { it.isNotEmpty() }.map { line ->
    val fields = line.split('\t', limit = SOURCE_FIELDS)
    SeedSource(fields[0], fields[1] == "1", fields[2].toInt(), fields[3], fields[4])
}

fun seedPageFrom(reply: String, on: Boolean): EntryPage.Found {
    val lines = reply.split('\n')
    val rows = lines.drop(1).map { line ->
        val (kind, key, text, weight) = line.split('\t')
        val words = WordKind.entries[kind.toInt()]
        DictionaryEntry(key, text, weight.toLong(), words, readOnly = !on)
    }
    return EntryPage.Found(lines.first().toIntOrNull() ?: 0, rows)
}

fun sourceName(wanted: String, fallback: String): String {
    val chosen = wanted.filterNot { it.isISOControl() }.trim().ifEmpty { fallback }
    if (chosen.codePointCount(0, chosen.length) <= LONGEST_SOURCE_NAME) return chosen
    return chosen.substring(0, chosen.offsetByCodePoints(0, LONGEST_SOURCE_NAME))
}

class SeedRepository(private val engine: MsimeEngine) : AutoCloseable {
    fun sources(): List<SeedSource> = seedSourcesFrom(engine.seedSources())

    fun listed(): List<SeedSource> = seedSourcesFrom(engine.listSeedSources())

    fun entries(source: SeedSource): EntrySource = object : EntrySource {
        override fun page(query: String, offset: Int, limit: Int): EntryPage =
            seedPageFrom(engine.browseSeed(source.id, offset, limit), source.on)

        override fun remove(entry: DictionaryEntry): EntryError? =
            EntryError.entries[engine.deleteWord(entry.kind.ordinal, entry.key, entry.text)]
                .takeIf { it != EntryError.NONE }
    }

    fun releaseSwitchedOff() = engine.releaseSwitchedOffSeeds()

    fun switch(id: String, on: Boolean): Boolean = engine.switchSeed(id, on)

    fun rename(id: String, name: String): Boolean = engine.renameSeed(id, name)

    fun delete(id: String): Boolean = engine.deleteSeed(id)

    fun save(id: String, old: DictionaryEntry, word: String, typed: String, weight: Long?): SaveResult =
        saveResultFrom(engine.saveSeedWord(id, old.key, old.text, word, typed, weight ?: -1L))

    fun packDue(format: String): Boolean = engine.seedPackDue(format)

    fun forgetPack(pack: String): Int = engine.forgetSeedPack(pack)

    fun beginImport(): SeedImportJob = engine.beginSeedImport()

    override fun close() = engine.close()
}

fun openSeedRepository(context: Context): SeedRepository {
    val engine = MsimeEngine()
    BundledDictionaries.open(engine, context)
    return SeedRepository(engine)
}
