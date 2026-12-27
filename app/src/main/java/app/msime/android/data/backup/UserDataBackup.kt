package app.msime.android.data.backup

import app.msime.android.core.MsimeEngine
import app.msime.android.engine.clearUserData
import app.msime.android.engine.exportUserData
import app.msime.android.engine.mergeUserData
import app.msime.android.engine.useUserData
import java.io.File
import java.util.concurrent.Executor

class UserDataBackup(
    private val directory: File,
    private val engineThread: Executor,
    private val awaitingImport: File? = null
) : UserDataPort {
    override fun clear(): Boolean {
        val dropped = awaitingImport == null || !awaitingImport.exists() || awaitingImport.delete()
        return onStore { it.clearUserData() } && dropped
    }

    override fun export(directory: File): Boolean =
        onStore { it.exportUserData(File(directory, SNAPSHOT).absolutePath) }

    override fun merge(snapshot: File, seeds: File): Boolean =
        onStore { it.mergeUserData(snapshot.absolutePath, seeds.absolutePath) >= 0 }

    private fun onStore(action: (MsimeEngine) -> Boolean): Boolean = engineThread.await {
        MsimeEngine().use { it.useUserData(directory.absolutePath) && action(it) }
    }

    private companion object {
        val SNAPSHOT = File(BackupPaths.SNAPSHOT).name
    }
}
