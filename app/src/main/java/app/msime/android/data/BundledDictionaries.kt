package app.msime.android.data

import android.content.Context
import android.content.pm.ApplicationInfo
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.diagnostics.DiagnosticEvent
import app.msime.android.data.diagnostics.diagnosticLog
import java.io.File

object BundledDictionaries {
    private val wubiFiles = listOf("wubi86.msd", "wubi98.msd", "wubixsj.msd")

    fun pinyin(context: Context): File = file(context, "pinyin.msd")

    fun wubiVersion(stored: Int): Int = if (stored in wubiFiles.indices) stored else 0

    fun wubi(context: Context, version: Int): File = file(context, wubiFiles[wubiVersion(version)])

    fun open(engine: MsimeEngine, context: Context): Boolean {
        AssetInstaller.installIfNeeded(context)
        val pinyin = pinyin(context)
        val english = file(context, "english.msd")
        val userData = AssetInstaller.userDataDir(context)
        val opened = engine.init(pinyin.absolutePath, english.absolutePath, userData.absolutePath)
        require(engine, context, pinyin, opened)
        require(engine, context, english, english.isFile)
        return opened && english.isFile
    }

    fun loadWubi(engine: MsimeEngine, context: Context, version: Int): Boolean {
        val wubi = wubi(context, version)
        val opened = engine.loadWubi(wubi.absolutePath)
        require(engine, context, wubi, opened)
        return opened
    }

    fun loadZhuyin(engine: MsimeEngine, context: Context): Boolean {
        val zhuyin = file(context, "zhuyin.msd")
        val opened = engine.loadZhuyin(zhuyin.absolutePath)
        require(engine, context, zhuyin, opened)
        return opened
    }

    private fun file(context: Context, name: String): File = File(AssetInstaller.dictDir(context), name)

    private fun require(engine: MsimeEngine, context: Context, dictionary: File, opened: Boolean) {
        if (opened || engine.closed) return
        val failure = IllegalStateException("bundled dictionary did not open: ${dictionary.name}")
        diagnosticLog(context).failure(DiagnosticEvent.DICTIONARY_FAILED, failure)
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) throw failure
    }
}
