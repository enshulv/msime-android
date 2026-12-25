package app.msime.android.core

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.FileWriter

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
        val marker = File(dictDir(context), ".version")
        val installed = installTime(context)
        if (marker.exists() && installed == readText(marker)) return
        try {
            var complete = true
            for (folder in listOf("dict", "helpcode", "opencc")) {
                val target = File(context.filesDir, folder)
                if (!target.exists()) target.mkdirs()
                for (name in context.assets.list(folder).orEmpty()) {
                    if (!copyAsset(context, "$folder/$name", File(target, name))) complete = false
                }
            }
            if (complete) writeText(marker, installed)
        } catch (ignored: Exception) {
        }
    }

    private fun installTime(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
    } catch (e: Exception) {
        "0"
    }

    private fun readText(file: File): String = try {
        file.reader(Charsets.UTF_8).buffered().use { reader ->
            reader.readLine()?.trim { it <= ' ' } ?: ""
        }
    } catch (e: Exception) {
        ""
    }

    private fun writeText(file: File, text: String) {
        try {
            FileWriter(file).use { it.write(text) }
        } catch (ignored: Exception) {
        }
    }

    private fun copyAsset(context: Context, assetPath: String, target: File): Boolean {
        val temp = File(target.parentFile, target.name + ".tmp")
        try {
            context.assets.open(assetPath).use { input ->
                FileOutputStream(temp).use { output ->
                    input.copyTo(output, 64 * 1024)
                    output.flush()
                }
            }
        } catch (ignored: Exception) {
            temp.delete()
            return false
        }
        if (target.exists()) target.delete()
        if (temp.renameTo(target)) return true
        temp.delete()
        return false
    }
}
