package app.msime.android.home

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import app.msime.android.theme.Design
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import com.google.android.material.appbar.MaterialToolbar
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

abstract class DataPage(private val titleId: Int) : AppCompatActivity() {
    protected lateinit var content: LinearLayout
        private set
    private lateinit var status: TextView
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.applyToActivity(this)
        setContentView(R.layout.activity_data_page)
        val toolbar: MaterialToolbar = findViewById(R.id.toolbar)
        val colors = Design.colors(this)
        findViewById<View>(android.R.id.content).setBackgroundColor(colors.bg)
        (findViewById<View>(R.id.page_content).parent.parent as View).setBackgroundColor(colors.bg)
        toolbar.setBackgroundColor(colors.bg)
        toolbar.elevation = 0f
        window.statusBarColor = colors.bg
        window.navigationBarColor = colors.bg
        toolbar.setTitle(titleId)
        toolbar.setNavigationIcon(app.msime.android.R.drawable.ic_design_arrow_back)
        toolbar.setNavigationOnClickListener { finish() }
        content = findViewById(R.id.page_content)
        status = TextView(this)
        status.setPadding(Ui.dp(this, 8f), Ui.dp(this, 8f), Ui.dp(this, 8f), Ui.dp(this, 8f))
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

    protected fun note(text: String) {
        val view = TextView(this)
        view.text = text
        view.setPadding(Ui.dp(this, 8f), Ui.dp(this, 4f), Ui.dp(this, 8f), Ui.dp(this, 4f))
        content.addView(view)
    }

    protected fun action(card: LinearLayout, title: Int, onClick: () -> Unit) {
        card.addView(Ui.row(this, 0, getString(title), null, null) { onClick() })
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
