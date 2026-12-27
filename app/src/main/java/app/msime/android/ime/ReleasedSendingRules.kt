package app.msime.android.ime

import android.content.Context
import app.msime.android.net.NetFeature
import app.msime.android.services.NetworkNotices
import app.msime.android.upgrade.SendingRules

internal fun releasedSendingRules(context: Context): SendingRules {
    val notices = NetworkNotices(context)
    return SendingRules(notices) { notices.destinations(NetFeature.VOICE).isEmpty() }
}
