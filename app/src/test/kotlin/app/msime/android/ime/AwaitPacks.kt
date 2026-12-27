package app.msime.android.ime

import android.os.Looper
import org.robolectric.Shadows.shadowOf

fun awaitPacks() {
    packReader.submit {}.get()
    shadowOf(Looper.getMainLooper()).idle()
}
