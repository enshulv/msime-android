package app.msime.android.core

import android.content.Context
import app.msime.android.data.AssetSync
import java.io.File

object AssetInstaller {
    fun dictDir(context: Context): File {
        val dir = File(context.filesDir, "dict")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun conversionDir(context: Context): File = File(context.filesDir, "opencc")

    fun userDictFile(context: Context): File = File(context.filesDir, "user_dict.tsv")

    fun userDataDir(context: Context): File = File(context.filesDir, "userdata")

    @Synchronized
    fun installIfNeeded(context: Context) {
        val sync = AssetSync(
            list = { context.assets.list(it)?.toList().orEmpty() },
            open = { context.assets.open(it) }
        )
        sync.install(context.filesDir, installStamp(context))
    }

    @Synchronized
    fun forgetInstall(context: Context) {
        File(dictDir(context), ".version").delete()
    }

    @Suppress("DEPRECATION")
    private fun installStamp(context: Context): String = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        "${info.versionName}/${info.versionCode}/${info.lastUpdateTime}"
    } catch (e: Exception) {
        "0"
    }
}
