package app.msime.android.theme

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.res.ResourcesCompat
import app.msime.android.R
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.read
import java.io.File
import java.io.IOException

object Fonts {
    const val SYSTEM = "system"
    private const val SYSTEM_LATIN_FILE = "/system/fonts/Roboto-Regular.ttf"
    private const val FALLBACK = "sans-serif"

    private val built = mutableMapOf<String, Typeface>()

    fun library(context: Context): FontLibrary =
        FontLibrary(File(context.applicationContext.filesDir, "fonts"), readable = ::isReadable)

    fun regular(context: Context): Typeface = typeface(context, R.font.noto_sans_sc_regular, Typeface.DEFAULT)

    fun medium(context: Context): Typeface = typeface(context, R.font.noto_sans_sc_medium, Typeface.DEFAULT_BOLD)

    fun keys(context: Context, medium: Boolean): Typeface {
        val chinese = ThemeManager.prefs(context).read(SettingKeys.AppearanceFont) ?: SettingKeys.AppearanceFont.DEFAULT
        val latin = ThemeManager.prefs(context).read(SettingKeys.AppearanceEnglishFont).orEmpty()
        val usual = chinese == SettingKeys.AppearanceFont.DEFAULT && latin.isEmpty()
        if (!usual || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return if (medium) medium(context) else regular(context)
        }
        return built.getOrPut("keys|$medium") {
            lettered(
                context,
                if (medium) R.font.figtree_medium else R.font.figtree_regular,
                if (medium) R.font.noto_sans_sc_medium else R.font.noto_sans_sc_regular
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun lettered(context: Context, letters: Int, rest: Int): Typeface {
        fun family(resource: Int) = FontFamily.Builder(Font.Builder(context.resources, resource).build()).build()
        return Typeface.CustomFallbackBuilder(family(letters))
            .addCustomFallback(family(rest))
            .setSystemFallback(FALLBACK)
            .build()
    }

    private fun typeface(context: Context, builtInResource: Int, system: Typeface): Typeface {
        val preferences = ThemeManager.prefs(context)
        val chinese = preferences.read(SettingKeys.AppearanceFont)
            ?: SettingKeys.AppearanceFont.DEFAULT
        val latin = preferences.read(SettingKeys.AppearanceEnglishFont).orEmpty()
        val library = library(context)
        val chineseFile = library.file(chinese)
        val latinFile = library.file(latin) ?: File(SYSTEM_LATIN_FILE).takeIf { latin == SYSTEM && it.isFile }
        val builtIn = { ResourcesCompat.getFont(context, builtInResource) ?: system }
        if (chineseFile == null && latinFile == null) return if (chinese == SYSTEM) system else builtIn()
        val files = listOfNotNull(latinFile, chineseFile)
        val key = "$builtInResource|$chinese|" + files.joinToString("|") { "$it@${it.lastModified()}" }
        return built.getOrPut(key) {
            combined(context, builtInResource, files, chinese == SYSTEM) ?: builtIn()
        }
    }

    private fun combined(context: Context, builtInResource: Int, files: List<File>, systemRest: Boolean): Typeface? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            chained(context, builtInResource, files, systemRest)
        } else {
            files.lastOrNull { it.path != SYSTEM_LATIN_FILE }?.let { Typeface.Builder(it).build() }
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun chained(context: Context, builtInResource: Int, files: List<File>, systemRest: Boolean): Typeface? =
        try {
            val families = files.map { FontFamily.Builder(Font.Builder(it).build()).build() }.toMutableList()
            if (!systemRest) {
                families += FontFamily.Builder(Font.Builder(context.resources, builtInResource).build()).build()
            }
            val builder = Typeface.CustomFallbackBuilder(families.first())
            for (family in families.drop(1)) builder.addCustomFallback(family)
            builder.setSystemFallback(FALLBACK).build()
        } catch (e: IOException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: IndexOutOfBoundsException) {
            null
        }

    private fun isReadable(file: File): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        isFont(file)
    } else {
        Typeface.Builder(file).build() != null
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun isFont(file: File): Boolean = try {
        Font.Builder(file).build()
        true
    } catch (e: IOException) {
        false
    } catch (e: IllegalArgumentException) {
        false
    } catch (e: IndexOutOfBoundsException) {
        false
    }
}
