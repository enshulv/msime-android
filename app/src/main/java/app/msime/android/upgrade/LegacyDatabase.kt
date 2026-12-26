package app.msime.android.upgrade

import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import java.io.File

internal fun <T> readingCopy(source: File, scratch: File, read: (SQLiteDatabase) -> T): T {
    val directory = File(scratch, source.name + ".copy")
    directory.deleteRecursively()
    try {
        val copy = source.copyTo(File(directory, source.name))
        for (suffix in listOf("-wal", "-journal")) {
            val log = File(source.path + suffix)
            if (log.exists()) log.copyTo(File(copy.path + suffix))
        }
        val keepDamagedFile = DatabaseErrorHandler {}
        val flags = SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS
        return SQLiteDatabase.openDatabase(copy.path, null, flags, keepDamagedFile).use(read)
    } finally {
        directory.deleteRecursively()
    }
}

internal fun SQLiteDatabase.columns(table: String): Set<String> =
    rawQuery("PRAGMA table_info($table)", null).use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) }
    }
