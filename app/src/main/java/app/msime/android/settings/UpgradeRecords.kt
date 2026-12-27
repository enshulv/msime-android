package app.msime.android.settings

import android.content.Context
import android.content.SharedPreferences

fun upgradeRecords(context: Context): SharedPreferences =
    context.getSharedPreferences("msime_upgrade", Context.MODE_PRIVATE)

private const val NOTICE_CLOSED = "released_notice_closed"

fun SharedPreferences.closeReleasedNotice() {
    edit().putBoolean(NOTICE_CLOSED, true).commit()
}

fun SharedPreferences.releasedNoticeClosed(): Boolean = getBoolean(NOTICE_CLOSED, false)

fun releasedPreferences(context: Context): (String) -> Map<String, *> =
    { context.getSharedPreferences(it, Context.MODE_PRIVATE).all }
