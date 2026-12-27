/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import app.msime.android.data.SeedRepository
import app.msime.android.data.Tally
import app.msime.android.data.seedReplyFrom
import app.msime.android.data.sourceName
import java.util.concurrent.Executor

private const val SOURCE_MARK = "pack:community-"
private const val PINYIN = "pinyin"
private const val READY = 0
private const val NOTHING = 1

sealed interface DictionaryInstall {
    data class Installed(val tally: Tally) : DictionaryInstall

    data object NotPinyin : DictionaryInstall

    data object Failed : DictionaryInstall
}

class SharedDictionaries(private val repository: () -> SeedRepository, private val engine: Executor) :
    DictionaryStore {
    override fun revisions(): Map<String, Long> = engine.onEngine {
        repository().use { open ->
            open.listed().filter { it.format.startsWith(SOURCE_MARK) }.mapNotNull { source ->
                val mark = source.format.removePrefix(SOURCE_MARK)
                val revision = mark.substringAfterLast(':').toLongOrNull() ?: return@mapNotNull null
                mark.substringBeforeLast(':') to revision
            }.toMap()
        }
    }

    override fun install(work: ResourceWork): DictionaryInstall {
        val words = (work.content as? ResourceContent.Words)?.words.orEmpty()
        if (words.isEmpty() || words.any { it.kind != PINYIN }) return DictionaryInstall.NotPinyin
        val readable = words.filterNot { it.word.startsWith("#") || it.word.startsWith("---") }
        val unreadable = words.size - readable.size
        if (readable.isEmpty()) return DictionaryInstall.Installed(Tally(0, 0, unreadable))
        val lines = readable.joinToString("") {
            val reading = it.code.lowercase().replace('\'', ' ')
            "${it.word}\t$reading\t${it.weight.coerceAtMost(Int.MAX_VALUE.toLong())}\n"
        }
        val open = engine.onEngine(repository)
        try {
            val job = engine.onEngine { open.beginImport() }
            try {
                val read = job.readText(lines)
                return engine.onEngine { keep(work, open, job::commit, read, unreadable) }
            } finally {
                engine.onEngine { job.close() }
            }
        } finally {
            engine.onEngine { open.close() }
        }
    }

    private fun keep(
        work: ResourceWork,
        open: SeedRepository,
        commit: (String, String) -> Boolean,
        read: String,
        unreadable: Int
    ): DictionaryInstall {
        val reply = seedReplyFrom(read)
        val stored = when (reply.status) {
            READY -> commit(nameFor(work, open), "$SOURCE_MARK${work.id}:${work.revision}")
            NOTHING -> true
            else -> false
        }
        if (!stored) return DictionaryInstall.Failed
        return DictionaryInstall.Installed(Tally(reply.imported, reply.skipped, reply.failed + unreadable))
    }

    private fun nameFor(work: ResourceWork, open: SeedRepository): String =
        open.listed().firstOrNull { it.format.startsWith("$SOURCE_MARK${work.id}:") }?.name
            ?: sourceName(work.name, work.name)
}
