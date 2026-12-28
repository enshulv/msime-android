package app.msime.android.home

import app.msime.android.data.backup.PackCounts
import app.msime.android.data.backup.PacksPort
import app.msime.android.data.custom.helpcodeTables
import app.msime.android.packs.KeptHelpcode
import app.msime.android.packs.PackStore
import app.msime.android.packs.copyTo
import app.msime.android.packs.restoreFrom
import app.msime.android.packs.sameBytes
import java.io.File

class PackBackup(private val files: File, private val store: PackStore = PackStore.at(files)) : PacksPort {
    override fun export(directory: File, room: Long): Int = store.copyTo(directory, room)

    override fun restore(directory: File, customHelpcode: File): PackCounts {
        val arrivals = store.restoreFrom(directory)
        arrivals.keptHelpcodes.forEach { keepCopyHere(it, customHelpcode) }
        return PackCounts(arrivals.skipped, arrivals.kept, arrivals.leftOff)
    }

    private fun keepCopyHere(pack: KeptHelpcode, customHelpcode: File) {
        val incoming = File(customHelpcode, "${pack.id}.txt")
        if (!incoming.isFile || !sameBytes(incoming, pack.carried)) return
        if (helpcodeTables(files).exists(pack.id)) {
            incoming.delete()
        } else {
            pack.here.copyTo(incoming, overwrite = true)
        }
    }
}
