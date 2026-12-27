package app.msime.android.ime

import android.util.Log

fun probe(what: String) {
    Log.i("msimeprobe", "$what pid=${android.os.Process.myPid()}")
}
