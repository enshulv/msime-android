package app.msime.android.dictionary

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.QuickPhraseLoader
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ui.TraditionalDisplay
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.io.File

private const val ENGLISH_WORD_KEY = "="

class DictionaryActivity : AppCompatActivity() {
    private var engine: MsimeEngine? = null
    private val liveEngine: MsimeEngine
        get() = engine!!
    private lateinit var settings: SettingsStore
    private lateinit var wordsList: LinearLayout
    private lateinit var phrasesList: LinearLayout
    private lateinit var codeInput: TextInputEditText
    private lateinit var textInput: TextInputEditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsStore(this)
        AssetInstaller.installIfNeeded(this)
        val engine = MsimeEngine()
        this.engine = engine
        val dictDir = AssetInstaller.dictDir(this)
        engine.init(
            File(dictDir, "pinyin.dict").absolutePath,
            File(dictDir, "english.dict").absolutePath,
            AssetInstaller.userDataDir(this).absolutePath
        )
        engine.importUserDictionary(AssetInstaller.userDictFile(this).absolutePath)
        QuickPhraseLoader(
            { settings.getString(SettingsStore.K_QUICK_PHRASES, "") },
            engine::importQuickPhrases,
            { settings.setString(SettingsStore.K_QUICK_PHRASES, null) }
        ).load()

        ThemeManager.applyToActivity(this)
        setContentView(R.layout.activity_dictionary)
        val toolbar: MaterialToolbar = findViewById(R.id.toolbar)
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        toolbar.setNavigationOnClickListener { finish() }
        val content: LinearLayout = findViewById(R.id.dictionary_content)

        content.addView(Ui.sectionHeader(this, "用户词库"))
        val wordsCard = Ui.card(this)
        val wordsInner = wordsCard.getChildAt(0) as LinearLayout
        val importExport = LinearLayout(this)
        importExport.orientation = LinearLayout.HORIZONTAL
        val export = Ui.button(this, "导出到剪贴板", true)
        export.setOnClickListener { exportWords() }
        importExport.addView(export, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val importButton = Ui.button(this, "从剪贴板导入", true)
        importButton.setOnClickListener { importWords() }
        importExport.addView(importButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        wordsInner.addView(importExport)
        wordsList = LinearLayout(this)
        wordsList.orientation = LinearLayout.VERTICAL
        wordsInner.addView(wordsList)
        content.addView(wordsCard)

        content.addView(Ui.sectionHeader(this, "快捷短语"))
        val phrasesCard = Ui.card(this)
        val phrasesInner = phrasesCard.getChildAt(0) as LinearLayout
        val codeLayout = TextInputLayout(this)
        codeLayout.hint = "编码，如 nh"
        codeInput = TextInputEditText(this)
        codeInput.isSingleLine = true
        codeLayout.addView(codeInput)
        phrasesInner.addView(codeLayout)

        val textLayout = TextInputLayout(this)
        textLayout.hint = "短语内容"
        val textParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        textParams.topMargin = Ui.dp(this, 6f)
        textLayout.layoutParams = textParams
        textInput = TextInputEditText(this)
        textInput.isSingleLine = true
        textLayout.addView(textInput)
        phrasesInner.addView(textLayout)

        val add = Ui.button(this, "添加快捷短语", false)
        val addParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        addParams.topMargin = Ui.dp(this, 8f)
        addParams.bottomMargin = Ui.dp(this, 4f)
        add.layoutParams = addParams
        add.setOnClickListener { addPhrase() }
        phrasesInner.addView(add)

        phrasesList = LinearLayout(this)
        phrasesList.orientation = LinearLayout.VERTICAL
        phrasesInner.addView(phrasesList)
        content.addView(phrasesCard)

        refreshWords()
        refreshPhrases()
        TraditionalDisplay(this).apply(findViewById(android.R.id.content))
    }

    private fun listRow(text: String, onLongClick: () -> Unit): TextView {
        val row = TextView(this)
        row.text = text
        row.textSize = 14f
        row.typeface = Ui.regular(this)
        row.setTextColor(
            Ui.attrColor(this, com.google.android.material.R.attr.colorOnSurface, 0xFF191D18.toInt())
        )
        row.setPadding(0, dp(10), 0, dp(10))
        row.setOnLongClickListener {
            onLongClick()
            true
        }
        return row
    }

    private fun emptyRow(text: String): TextView {
        val empty = TextView(this)
        empty.text = text
        empty.setTextColor(
            Ui.attrColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF414942.toInt())
        )
        empty.textSize = 12f
        empty.setPadding(0, dp(8), 0, dp(4))
        return empty
    }

    private fun exportWords() {
        val words = liveEngine.userWords()
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager?
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("msime-user-words", words.joinToString("\n")))
            toast("已导出 " + words.size + " 条到剪贴板")
        }
    }

    private fun importWords() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager?
        if (clipboard == null || !clipboard.hasPrimaryClip()) {
            toast("剪贴板为空")
            return
        }
        val clip = clipboard.primaryClip
        if (clip == null || clip.itemCount == 0) return
        val text: CharSequence = clip.getItemAt(0).coerceToText(this) ?: return
        var imported = 0
        for (rawLine in text.toString().split('\n')) {
            val line = rawLine.trim { it <= ' ' }
            if (line.isEmpty()) continue
            val parts = line.split('\t').dropLastWhile { it.isEmpty() }
            if (parts.size >= 2) {
                if (liveEngine.addUserWord(parts[0], parts[1])) imported++
            }
        }
        liveEngine.saveUserDictionary()
        refreshWords()
        toast("已导入 $imported 条")
    }

    private fun addPhrase() {
        val code = codeInput.text?.toString()?.trim { it <= ' ' } ?: ""
        val text = textInput.text?.toString()?.trim { it <= ' ' } ?: ""
        if (code.isEmpty() || text.isEmpty()) {
            toast("请填写编码和内容")
            return
        }
        liveEngine.addQuickPhrase(code, text)
        codeInput.setText("")
        textInput.setText("")
        refreshPhrases()
    }

    private fun refreshWords() {
        wordsList.removeAllViews()
        val words = liveEngine.userWords()
        if (words.isEmpty()) {
            wordsList.addView(emptyRow("暂无用户词（输入并选词后会自动学习）"))
            return
        }
        val display = TraditionalDisplay(this)
        for (entry in words) {
            val parts = entry.split('\t').dropLastWhile { it.isEmpty() }
            val text = if (parts.size > 1) parts[1] else entry
            val key = if (parts.isNotEmpty()) parts[0] else ""
            val weight = if (parts.size > 2) parts[2] else ""
            val typed = if (key.startsWith(ENGLISH_WORD_KEY)) "" else "   [$key]"
            wordsList.addView(
                listRow(display.text("$text$typed   ×$weight")) {
                    if (liveEngine.removeUserWord(text)) {
                        toast("已删除 $text")
                        refreshWords()
                    }
                }
            )
        }
    }

    private fun refreshPhrases() {
        phrasesList.removeAllViews()
        val phrases = liveEngine.quickPhrases()
        if (phrases.isEmpty()) {
            phrasesList.addView(emptyRow("暂无快捷短语"))
            return
        }
        val display = TraditionalDisplay(this)
        for (entry in phrases) {
            val parts = entry.split('\t', limit = 2)
            val text = if (parts.size > 1) parts[1] else entry
            val code = parts[0]
            phrasesList.addView(
                listRow(display.text("[$code]  $text")) {
                    liveEngine.removeQuickPhrase(text)
                    refreshPhrases()
                }
            )
        }
    }

    override fun onDestroy() {
        val current = engine
        if (current != null) {
            current.saveUserDictionary()
            current.close()
        }
        super.onDestroy()
    }

    private fun themeColor(attr: Int): Int {
        val value = TypedValue()
        theme.resolveAttribute(attr, value, true)
        return value.data
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
