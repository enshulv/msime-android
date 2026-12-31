package app.msime.android.theme

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class DesignKeyCaps(context: Context) : LinearLayout(context) {
    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun show(keys: List<String>, empty: String) {
        removeAllViews()
        if (keys.isEmpty()) return addView(DesignRows.bodyText(context, empty))
        keys.forEachIndexed { index, key ->
            val params = LayoutParams(LayoutParams.WRAP_CONTENT, Ui.dp(context, Design.KEY_CAP_HEIGHT_DP))
            if (index > 0) params.marginStart = Ui.dp(context, Design.KEY_CAP_GAP_DP)
            addView(cap(key), params)
        }
    }

    private fun cap(key: String): TextView {
        val colors = Design.colors(context)
        val view = TextView(context)
        view.text = key
        view.gravity = Gravity.CENTER
        view.includeFontPadding = false
        view.typeface = Ui.medium(context)
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.KEY_CAP_SP)
        view.setTextColor(colors.onSurfaceVariant)
        view.minWidth = Ui.dp(context, Design.KEY_CAP_HEIGHT_DP)
        val inset = Ui.dp(context, Design.KEY_CAP_INSET_DP)
        view.setPadding(inset, 0, inset, 0)
        view.background = Design.rounded(context, colors.surfaceContainerHighest, Design.KEY_CAP_RADIUS_DP)
        return view
    }
}
