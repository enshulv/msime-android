package app.msime.android.ime

import android.content.Context
import android.content.Intent
import android.graphics.PorterDuff
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ImageButton
import app.msime.android.R
import app.msime.android.panels.ToolbarView
import app.msime.android.services.NetworkNotices
import app.msime.android.settings.SettingsActivity
import app.msime.android.theme.ThemeManager

class ConsentHint(private val context: Context) : KeyboardFeature {
    private val notices = NetworkNotices(context)
    private var toolbarView: ToolbarView? = null
    private var button: ImageButton? = null

    override fun toolbarBuilt(toolbar: ViewGroup) {
        val themed = toolbar.context
        val hint = ImageButton(themed)
        hint.setImageResource(R.drawable.ic_consent_needed)
        hint.setColorFilter(ThemeManager.keyboardPalette(themed).icon, PorterDuff.Mode.SRC_IN)
        hint.setBackgroundResource(android.R.drawable.list_selector_background)
        hint.contentDescription = themed.getString(R.string.consent_needed)
        hint.setOnClickListener {
            context.startActivity(
                Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        toolbarView = toolbar as ToolbarView
        button = hint
        refresh()
    }

    override fun inputStarted(info: EditorInfo?, restarting: Boolean) = refresh()

    override fun inputViewStarted() = refresh()

    private fun refresh() {
        toolbarView?.flag(button?.takeIf { notices.pending().isNotEmpty() })
    }
}
