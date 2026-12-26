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

    fun open(engine: MsimeEngine, context: Context) {
        AssetInstaller.installIfNeeded(context)
        val pinyin = pinyin(context)
        val english = file(context, "english.msd")
        val userData = AssetInstaller.userDataDir(context)
        val opened = engine.init(pinyin.absolutePath, english.absolutePath, userData.absolutePath)
        require(context, pinyin, opened)
        require(context, english, english.isFile)
    }

    fun loadWubi(engine: MsimeEngine, context: Context, version: Int) {
        val wubi = wubi(context, version)
        require(context, wubi, engine.loadWubi(wubi.absolutePath))
    }

    fun loadZhuyin(engine: MsimeEngine, context: Context) {
        val zhuyin = file(context, "zhuyin.msd")
        require(context, zhuyin, engine.loadZhuyin(zhuyin.absolutePath))
    }

    private fun file(context: Context, name: String): File = File(AssetInstaller.dictDir(context), name)

    private fun require(context: Context, dictionary: File, opened: Boolean) {
        if (opened) return
        val failure = IllegalStateException("bundled dictionary did not open: ${dictionary.name}")
        diagnosticLog(context) { false }.failure(DiagnosticEvent.DICTIONARY_FAILED, failure)
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) throw failure
    }
}
