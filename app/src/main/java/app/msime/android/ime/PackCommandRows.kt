/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import app.msime.android.packs.Command
import app.msime.android.packs.CommandTemplate
import app.msime.android.packs.PackContent
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import java.time.LocalDateTime

private const val LONGEST_EXPANSION = 199

private class Ready(val trigger: String, val title: String, val template: CommandTemplate)

class PackCommandRows(context: Context, private val now: () -> LocalDateTime = LocalDateTime::now) {
    private val store by lazy { PackStore.at(context.filesDir) }
    private var sent: List<Triple<String, Long, Long>>? = null
    private var ready = emptyList<Ready>()

    fun reload() = readPacks(::changed) { loaded -> if (loaded != null) ready = loaded }

    fun lines(): String {
        val moment = now()
        return ready.joinToString("") { command ->
            val text = command.template.expand(moment)
            val usable = text.isNotEmpty() && text.length <= LONGEST_EXPANSION && text.none { it.isISOControl() }
            if (usable) "${command.trigger}\t${command.title}\t$text\n" else ""
        }
    }

    private fun changed(): List<Ready>? {
        val wanted = store.stamp(PackKind.COMMAND_TABLE)
        if (wanted == sent) return null
        val commands = store.enabled(PackKind.COMMAND_TABLE)
            .flatMap { (it.content as? PackContent.CommandTable)?.commands.orEmpty() }
        return commands.distinctBy(Command::trigger).mapNotNull(::parsed).also { sent = wanted }
    }

    private fun parsed(command: Command): Ready? =
        CommandTemplate.parse(command.template)?.let { Ready(command.trigger, command.title, it) }
}
