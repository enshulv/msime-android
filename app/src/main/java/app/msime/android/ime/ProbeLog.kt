package app.msime.android.ime

import android.util.Log
import android.view.inputmethod.InputConnection

fun probe(what: String, connection: InputConnection?) {
    Log.i(
        "msimeprobe",
        "$what connection=${System.identityHashCode(connection)} before=[${connection?.getTextBeforeCursor(40, 0)}] " +
            "after=[${connection?.getTextAfterCursor(40, 0)}] selected=[${connection?.getSelectedText(0)}]"
    )
}
