package app.msime.android.dictionary;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.File;

import app.msime.android.R;
import app.msime.android.core.AssetInstaller;
import app.msime.android.core.MsimeEngine;
import app.msime.android.settings.SettingsStore;

/** Material 3 screen to manage user dictionary entries and quick phrases. */
public class DictionaryActivity extends AppCompatActivity {

    private MsimeEngine engine;
    private SettingsStore settings;
    private LinearLayout wordsList;
    private LinearLayout phrasesList;
    private TextInputEditText codeInput;
    private TextInputEditText textInput;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new SettingsStore(this);
        AssetInstaller.installIfNeeded(this);
        engine = new MsimeEngine();
        File dictDir = AssetInstaller.dictDir(this);
        engine.init(new File(dictDir, "pinyin.dict").getAbsolutePath(),
                new File(dictDir, "english.dict").getAbsolutePath(),
                AssetInstaller.userDictFile(this).getAbsolutePath());
        String raw = settings.getString(SettingsStore.K_QUICK_PHRASES, "");
        if (raw != null && !raw.isEmpty()) {
            for (String line : raw.split("\n")) {
                String[] parts = line.split("\t", 2);
                if (parts.length == 2) engine.addQuickPhrase(parts[0], parts[1]);
            }
        }

        setContentView(R.layout.activity_dictionary);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        toolbar.setNavigationOnClickListener(v -> finish());
        LinearLayout content = findViewById(R.id.dictionary_content);

        // ----- user words -----
        MaterialCardView wordsCard = card();
        LinearLayout wordsInner = cardContent(wordsCard, "用户词库（长按删除）");
        LinearLayout importExport = new LinearLayout(this);
        importExport.setOrientation(LinearLayout.HORIZONTAL);
        MaterialButton export = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        export.setText("导出到剪贴板");
        export.setAllCaps(false);
        export.setOnClickListener(v -> exportWords());
        importExport.addView(export, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        MaterialButton importBtn = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        importBtn.setText("从剪贴板导入");
        importBtn.setAllCaps(false);
        importBtn.setOnClickListener(v -> importWords());
        importExport.addView(importBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        wordsInner.addView(importExport);
        wordsList = new LinearLayout(this);
        wordsList.setOrientation(LinearLayout.VERTICAL);
        wordsInner.addView(wordsList);
        content.addView(wordsCard);

        // ----- quick phrases -----
        MaterialCardView phrasesCard = card();
        LinearLayout phrasesInner = cardContent(phrasesCard, "快捷短语");
        TextInputLayout codeLayout = new TextInputLayout(this);
        codeLayout.setHint("编码，如 nh");
        codeInput = new TextInputEditText(this);
        codeInput.setSingleLine(true);
        codeLayout.addView(codeInput);
        phrasesInner.addView(codeLayout);

        TextInputLayout textLayout = new TextInputLayout(this);
        textLayout.setHint("短语内容");
        textLayout.setLayoutParams(marginsTop(dp(8)));
        textInput = new TextInputEditText(this);
        textInput.setSingleLine(true);
        textLayout.addView(textInput);
        phrasesInner.addView(textLayout);

        MaterialButton add = new MaterialButton(this);
        add.setText("添加快捷短语");
        add.setAllCaps(false);
        add.setOnClickListener(v -> addPhrase());
        phrasesInner.addView(add, marginsTop(dp(8)));

        phrasesList = new LinearLayout(this);
        phrasesList.setOrientation(LinearLayout.VERTICAL);
        phrasesInner.addView(phrasesList);
        content.addView(phrasesCard);

        refreshWords();
        refreshPhrases();
    }

    private MaterialCardView card() {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(themeColor(com.google.android.material.R.attr.colorSurfaceContainerLow));
        card.setRadius(dp(20));
        card.setCardElevation(0);
        card.setContentPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(12);
        card.setLayoutParams(params);
        return card;
    }

    private LinearLayout cardContent(MaterialCardView card, String title) {
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(13);
        titleView.setTextColor(themeColor(com.google.android.material.R.attr.colorPrimary));
        titleView.setTypeface(null, android.graphics.Typeface.BOLD);
        titleView.setPadding(0, 0, 0, dp(8));
        inner.addView(titleView);
        card.addView(inner);
        return inner;
    }

    private LinearLayout.LayoutParams marginsTop(int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = top;
        return params;
    }

    private TextView listRow(String text, Runnable onLongClick) {
        TextView row = new TextView(this);
        row.setText(text);
        row.setTextSize(15);
        row.setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurface));
        row.setPadding(0, dp(12), 0, dp(12));
        row.setOnLongClickListener(v -> {
            onLongClick.run();
            return true;
        });
        return row;
    }

    private void exportWords() {
        String[] words = engine.userWords();
        StringBuilder sb = new StringBuilder();
        for (String entry : words) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(entry);
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("msime-user-words", sb.toString()));
            Toast.makeText(this, "已导出 " + words.length + " 条到剪贴板", Toast.LENGTH_SHORT).show();
        }
    }

    private void importWords() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null || !clipboard.hasPrimaryClip()) {
            Toast.makeText(this, "剪贴板为空", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipData clip = clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return;
        CharSequence text = clip.getItemAt(0).coerceToText(this);
        if (text == null) return;
        int imported = 0;
        for (String line : text.toString().split("\n")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            String[] parts = line.split("\t");
            if (parts.length >= 2) {
                engine.addUserWord(parts[0], parts[1]);
                imported++;
            }
        }
        engine.saveUserDictionary();
        refreshWords();
        Toast.makeText(this, "已导入 " + imported + " 条", Toast.LENGTH_SHORT).show();
    }

    private void addPhrase() {
        String code = codeInput.getText() == null ? "" : codeInput.getText().toString().trim();
        String text = textInput.getText() == null ? "" : textInput.getText().toString().trim();
        if (code.isEmpty() || text.isEmpty()) {
            Toast.makeText(this, "请填写编码和内容", Toast.LENGTH_SHORT).show();
            return;
        }
        engine.addQuickPhrase(code, text);
        savePhrases();
        codeInput.setText("");
        textInput.setText("");
        refreshPhrases();
    }

    private void savePhrases() {
        String[] entries = engine.quickPhrases();
        StringBuilder sb = new StringBuilder();
        for (String entry : entries) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(entry);
        }
        settings.setString(SettingsStore.K_QUICK_PHRASES, sb.toString());
    }

    private void refreshWords() {
        wordsList.removeAllViews();
        String[] words = engine.userWords();
        if (words.length == 0) {
            TextView empty = new TextView(this);
            empty.setText("暂无用户词（输入并选词后会自动学习）");
            empty.setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant));
            empty.setTextSize(13);
            empty.setPadding(0, dp(8), 0, dp(4));
            wordsList.addView(empty);
            return;
        }
        for (String entry : words) {
            String[] parts = entry.split("\t");
            String text = parts.length > 1 ? parts[1] : entry;
            String key = parts.length > 0 ? parts[0] : "";
            String weight = parts.length > 2 ? parts[2] : "";
            wordsList.addView(listRow(text + "   [" + key + "]   ×" + weight, () -> {
                if (engine.removeUserWord(text)) {
                    Toast.makeText(this, "已删除 " + text, Toast.LENGTH_SHORT).show();
                    refreshWords();
                }
            }));
        }
    }

    private void refreshPhrases() {
        phrasesList.removeAllViews();
        String[] phrases = engine.quickPhrases();
        if (phrases.length == 0) {
            TextView empty = new TextView(this);
            empty.setText("暂无快捷短语");
            empty.setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant));
            empty.setTextSize(13);
            empty.setPadding(0, dp(8), 0, dp(4));
            phrasesList.addView(empty);
            return;
        }
        for (String entry : phrases) {
            String[] parts = entry.split("\t", 2);
            final String text = parts.length > 1 ? parts[1] : entry;
            String code = parts[0];
            phrasesList.addView(listRow("[" + code + "]  " + text, () -> {
                engine.removeQuickPhrase(text);
                savePhrases();
                refreshPhrases();
            }));
        }
    }

    @Override
    protected void onDestroy() {
        if (engine != null) {
            engine.saveUserDictionary();
            engine.close();
        }
        super.onDestroy();
    }

    private int themeColor(int attr) {
        android.util.TypedValue value = new android.util.TypedValue();
        getTheme().resolveAttribute(attr, value, true);
        return value.data;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
