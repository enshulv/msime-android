/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import app.msime.android.data.custom.CustomFiles
import app.msime.android.packs.Pack
import app.msime.android.packs.PackContent
import app.msime.android.packs.PackStore
import app.msime.android.settings.CustomSchemeChoice
import app.msime.android.settings.HelpcodeUse
import java.io.File

class PackHelpcode(private val filesDir: File, private val choice: CustomSchemeChoice) {
    private val custom = CustomFiles(File(filesDir, "helpcode/custom"), "txt")

    fun table(pack: Pack): ByteArray {
        val content = pack.content as PackContent.Helpcode
        return File(PackStore.at(filesDir).directory(pack.kind, pack.id), content.table).readBytes()
    }

    fun conflicts(pack: Pack): Boolean = custom.exists(pack.id) && !holds(pack.id, table(pack))

    fun inUse(pack: Pack): List<HelpcodeUse> = if (holds(pack.id, table(pack))) {
        HelpcodeUse.values().filter { choice.table(it) == selection(pack.id) }
    } else {
        emptyList()
    }

    fun use(pack: Pack, use: HelpcodeUse): Boolean {
        if (!custom.write(pack.id, table(pack))) return false
        choice.useTable(use, selection(pack.id))
        return true
    }

    fun withdraw(id: String, table: ByteArray) {
        if (holds(id, table) && custom.delete(id)) choice.forgetTable(id)
    }

    fun refresh(pack: Pack, old: ByteArray) {
        if (holds(pack.id, old)) custom.write(pack.id, table(pack))
    }

    private fun holds(id: String, table: ByteArray): Boolean = custom.read(id)?.contentEquals(table) == true

    private fun selection(id: String): String = CustomSchemeChoice.PREFIX + id
}
