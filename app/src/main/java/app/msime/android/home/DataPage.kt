package app.msime.android.home

import android.content.Context
import android.os.Bundle
import android.util.TypedValue
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.theme.Design
import app.msime.android.theme.DesignRows
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import app.msime.android.theme.pageContent
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private fun note(context: Context): TextView {
    val view = TextView(context)
    view.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.SUPPORTING_SP)
    view.typeface = Ui.regular(context)
    view.setTextColor(Design.colors(context).onSurfaceVariant)
    val side = Ui.dp(context, Design.SECTION_SIDE_DP)
    val gap = Ui.dp(context, NOTE_GAP_DP)
    view.setPadding(side, gap, side, gap)
    return view
}

private const val NOTE_GAP_DP = 5f

abstract class DataPage(private val titleId: Int) : AppCompatActivity() {
    protected lateinit var content: LinearLayout
        private set
    private lateinit var status: TextView
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.applyToActivity(this)
        content = pageContent(getString(titleId))
        status = note(this)
        render()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    protected abstract fun build()

    protected fun render() {
        content.removeAllViews()
        build()
        content.addView(status)
    }

    protected fun report(text: String) {
        status.text = text
    }

    protected fun card(): LinearLayout {
        val card = Ui.card(this)
        content.addView(card)
        return card.getChildAt(0) as LinearLayout
    }

    protected fun section(title: Int) = content.addView(Ui.sectionHeader(this, getString(title)))

    protected fun note(text: String) {
        val view = note(this)
        view.text = text
        content.addView(view)
    }

    protected fun action(card: LinearLayout, title: Int, icon: Int = 0, onClick: () -> Unit) {
        val trailing = icon.takeIf { it != 0 }?.let { DesignRows.endIcon(this, it) }
        card.addView(Ui.row(this, 0, getString(title), null, trailing) { onClick() })
    }

    protected fun ask(message: String, onConfirm: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok) { _, _ -> onConfirm() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    protected fun <T> background(working: Int, task: () -> T, done: (T) -> Unit) {
        report(getString(working))
        worker.execute {
            val result = task()
            runOnUiThread { if (!isDestroyed) done(result) }
        }
    }
}
