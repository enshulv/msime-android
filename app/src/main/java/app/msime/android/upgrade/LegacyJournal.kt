package app.msime.android.upgrade

import android.database.sqlite.SQLiteDatabase

internal data class Operation(
    val dictionary: String,
    val key: String,
    val value: String,
    val deleted: Boolean,
    val weight: Long,
    val userInserted: Boolean,
    val updatedAt: Long
)

internal data class Position(val context: String, val key: String, val value: String, val position: Int)

internal fun SQLiteDatabase.operations(): List<Operation> {
    val present = columns("user_dictionary_operations")
    check(present.isNotEmpty())
    val userInserted = if ("user_inserted" in present) "user_inserted" else "0"
    val query = "SELECT dictionary,key,value,operation,weight,$userInserted,updated_at " +
        "FROM user_dictionary_operations ORDER BY dictionary,key,weight DESC,value"
    return rawQuery(query, null).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    Operation(
                        cursor.getString(0),
                        cursor.getString(1),
                        cursor.getString(2),
                        cursor.getString(3) == "delete",
                        cursor.getLong(4),
                        cursor.getInt(5) == 1,
                        cursor.getLong(6)
                    )
                )
            }
        }
    }
}

internal fun SQLiteDatabase.positions(): List<Position> {
    val table = listOf("fixed_candidate_position_state", "fixed_candidate_positions")
        .firstOrNull { columns(it).isNotEmpty() } ?: return emptyList()
    val query = "SELECT context_key,entry_key,value,position FROM $table ORDER BY context_key,position"
    return rawQuery(query, null).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(Position(cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getInt(3)))
            }
        }
    }
}
