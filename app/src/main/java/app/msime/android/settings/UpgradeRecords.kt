package app.msime.android.settings

import android.content.Context
import android.content.SharedPreferences

fun upgradeRecords(context: Context): SharedPreferences =
    context.getSharedPreferences("msime_upgrade", Context.MODE_PRIVATE)

fun releasedPreferences(context: Context): (String) -> Map<String, *> =
    { context.getSharedPreferences(it, Context.MODE_PRIVATE).all }
