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

    fun installIfNeeded(context: Context) {
        val targetDir = dictDir(context)
        val marker = File(targetDir, ".version")
        val version = appVersion(context)
        if (marker.exists() && version == readText(marker)) return
        try {
            val names = context.assets.list("dict")
            if (names != null) {
                for (name in names) {
                    copyAsset(context, "dict/$name", File(targetDir, name))
                }
            }
            val helpcodeDir = File(context.filesDir, "helpcode")
            if (!helpcodeDir.exists()) helpcodeDir.mkdirs()
            val helpcodes = context.assets.list("helpcode")
            if (helpcodes != null) {
                for (name in helpcodes) {
                    copyAsset(context, "helpcode/$name", File(helpcodeDir, name))
                }
            }
            val conversion = conversionDir(context)
            if (!conversion.exists()) conversion.mkdirs()
            for (name in context.assets.list("opencc").orEmpty()) {
                copyAsset(context, "opencc/$name", File(conversion, name))
            }
            writeText(marker, version)
        } catch (ignored: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun appVersion(context: Context): String = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionName + "/" + info.versionCode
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

    private fun copyAsset(context: Context, assetPath: String, target: File) {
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
            return
        }
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            try {
                context.assets.open(assetPath).use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output, 64 * 1024) }
                }
            } catch (ignored: Exception) {
            }
            temp.delete()
        }
    }
}
