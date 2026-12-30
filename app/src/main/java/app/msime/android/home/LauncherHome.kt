package app.msime.android.home

import android.content.ComponentName
import android.content.Context
import app.msime.android.settings.SettingsActivity

internal fun launcherHome(context: Context): ComponentName = ComponentName(context, SettingsActivity::class.java)
