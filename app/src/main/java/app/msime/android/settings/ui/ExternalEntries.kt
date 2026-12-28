package app.msime.android.settings.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import app.msime.android.settings.SettingLevel
import app.msime.android.settings.SettingPage

data class ExternalEntry(val item: SearchItem, val section: String, val order: Int, val component: ComponentName)

object ExternalEntries {
    const val ACTION = "app.msime.android.action.SETTINGS_ENTRY"
    private const val PREFIX = "app.msime.android.settings."
    private const val DEFAULT_ORDER = 1000

    fun load(context: Context): List<ExternalEntry> {
        val packages = context.packageManager
        val query = Intent(ACTION).setPackage(context.packageName)
        return packages.queryIntentActivities(query, PackageManager.GET_META_DATA).mapNotNull { resolved ->
            val activity = resolved.activityInfo
            val data = activity.metaData ?: return@mapNotNull null
            val pageName = data.getString(PREFIX + "PAGE")?.uppercase()
            val page = SettingPage.values().firstOrNull { it.name == pageName } ?: return@mapNotNull null
            val levelName = data.getString(PREFIX + "LEVEL")?.uppercase()
            val level = SettingLevel.values().firstOrNull { it.name == levelName } ?: SettingLevel.BASIC
            val component = ComponentName(activity.packageName, activity.name)
            val summary = if (activity.descriptionRes == 0) "" else context.getString(activity.descriptionRes)
            val synonyms = text(context, data, PREFIX + "SYNONYMS").split(',').map { it.trim() }
            val title = activity.loadLabel(packages).toString()
            ExternalEntry(
                SearchItem(title, summary, synonyms.filter { it.isNotEmpty() }, page, component.className, level),
                text(context, data, PREFIX + "SECTION"),
                data.getInt(PREFIX + "ORDER", DEFAULT_ORDER),
                component
            )
        }
    }

    private fun text(context: Context, data: Bundle, key: String): String {
        val resource = data.getInt(key)
        return if (resource != 0) context.getString(resource) else data.getString(key).orEmpty()
    }
}
