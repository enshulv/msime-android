package app.msime.android.keyboard

import android.graphics.RectF
import android.view.View
import app.msime.android.R
import kotlin.math.abs

class CancelSlide(private val view: View, private val popup: () -> KeyPopup?) {
    private var armed = false

    val showing: Boolean get() = popup()?.isCancelShowing == true

    fun follow(anchor: (KeyPopup) -> RectF?, raised: Float, across: Float) {
        val popup = popup() ?: return
        val density = view.resources.displayMetrics.density
        if (!popup.isCancelShowing) {
            if (raised <= SLIDE_OPEN_DP * density || raised < abs(across)) return
            val rect = anchor(popup) ?: return
            popup.dismissPreview()
            popup.showCancel(rect)
            armed = false
            view.announceForAccessibility(view.context.getString(R.string.voice_slide_up_cancel))
        }
        val reach = if (armed) SlideReach.SLID.keep else SlideReach.SLID.arm
        val aimed = raised > reach * density
        if (aimed == armed) return
        armed = aimed
        popup.armSlide(clear = aimed, undo = false)
        if (aimed) view.announceForAccessibility(view.context.getString(R.string.voice_release_cancel))
    }

    fun finish(): Boolean {
        val popup = popup() ?: return false
        if (!popup.isCancelShowing) return false
        popup.dismissClear()
        return armed
    }
}
