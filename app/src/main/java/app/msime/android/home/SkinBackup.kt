/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Context
import app.msime.android.R
import app.msime.android.data.backup.RestoreMode
import app.msime.android.data.backup.SkinCounts
import app.msime.android.data.backup.SkinsPort
import app.msime.android.skin.CopiedSkins
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.SkinLibrary
import java.io.File

class SkinBackup(private val context: Context) : SkinsPort {
    private val library = SkinLibrary.of(context)

    override fun export(directory: File): Int? = library.copyTo(directory)

    override fun restorer(mode: RestoreMode): (File?, Boolean) -> SkinCounts {
        val synced = mode == RestoreMode.SYNC
        val settleChoices = SkinChoice.of(context).settler()
        return { directory, settingsRestored ->
            val arrived = LinkedHashMap<String, String>()
            var copied: CopiedSkins? = null
            try {
                copied = directory?.let {
                    library.importFrom(it, context.getString(R.string.skins_copy_suffix), arrived)
                }
            } finally {
                val here = library.list().map { it.id }.toSet()
                val arrivedHere: ((String) -> String?)? = when {
                    !settingsRestored -> null
                    directory != null -> arrived::get
                    synced -> { id -> id.takeIf(here::contains) }
                    else -> null
                }
                settleChoices(arrivedHere, synced)
            }
            SkinCounts(copied?.failed ?: 0, copied?.full ?: 0)
        }
    }
}
