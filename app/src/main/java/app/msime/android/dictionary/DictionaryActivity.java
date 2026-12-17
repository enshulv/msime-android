package app.msime.android.dictionary;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

import app.msime.android.core.AssetInstaller;
import app.msime.android.core.MsimeEngine;
import app.msime.android.settings.SettingsStore;

/** Manage user dictionary entries and quick phrases. */
public class DictionaryActivity extends Activity {

    private MsimeEngine engine;
    private SettingsStore settings;
    private LinearLayout wordsList;
    private LinearLayout phrasesList;
    private EditText codeInput;
    private EditText textInput;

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

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(32));
        root.setBackgroundColor(Color.rgb(246, 247, 249));
        scroll.addView(root);
        setContentView(scroll);
        setTitle("用户词库与快捷短语");

        TextView wordsHeader = new TextView(this);
        wordsHeader.setText("用户词库（长按删除）");
        wordsHeader.setTextSize(14);
        wordsHeader.setTextColor(Color.rgb(37, 99, 235));
        wordsHeader.setPadding(dp(4), dp(8), dp(4), dp(8));
        root.addView(wordsHeader);

        LinearLayout importExport = new LinearLayout(this);
        importExport.setOrientation(LinearLayout.HORIZONTAL);
        Button export = new Button(this);
        export.setText("导出到剪贴板");
        export.setOnClickListener(v -> exportWords());
        importExport.addView(export, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button importBtn = new Button(this);
        importBtn.setText("从剪贴板导入");
        importBtn.setOnClickListener(v -> importWords());
        importExport.addView(importBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(importExport);

        wordsList = new LinearLayout(this);
        wordsList.setOrientation(LinearLayout.VERTICAL);
        root.addView(wordsList);

        TextView phrasesHeader = new TextView(this);
        phrasesHeader.setText("快捷短语（编码 + 内容）");
        phrasesHeader.setTextSize(14);
        phrasesHeader.setTextColor(Color.rgb(37, 99, 235));
        phrasesHeader.setPadding(dp(4), dp(20), dp(4), dp(8));
        root.addView(phrasesHeader);

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        codeInput = new EditText(this);
        codeInput.setHint("编码，如 nh");
        codeInput.setTextSize(14);
        inputRow.addView(codeInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        textInput = new EditText(this);
        textInput.setHint("短语内容");
        textInput.setTextSize(14);
        inputRow.addView(textInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        root.addView(inputRow);

        Button add = new Button(this);
        add.setText("添加快捷短语");
        add.setOnClickListener(v -> addPhrase());
        root.addView(add, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        phrasesList = new LinearLayout(this);
        phrasesList.setOrientation(LinearLayout.VERTICAL);
        root.addView(phrasesList);

        refreshWords();
        refreshPhrases();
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
        String code = codeInput.getText().toString().trim();
        String text = textInput.getText().toString().trim();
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
            empty.setTextColor(Color.rgb(107, 114, 128));
            empty.setTextSize(13);
            empty.setPadding(dp(4), dp(8), dp(4), dp(8));
            wordsList.addView(empty);
            return;
        }
        for (String entry : words) {
            String[] parts = entry.split("\t");
            String text = parts.length > 1 ? parts[1] : entry;
            String key = parts.length > 0 ? parts[0] : "";
            String weight = parts.length > 2 ? parts[2] : "";
            TextView row = new TextView(this);
            row.setText(text + "   [" + key + "]   ×" + weight);
            row.setTextSize(15);
            row.setTextColor(Color.rgb(31, 41, 55));
            row.setPadding(dp(8), dp(12), dp(8), dp(12));
            row.setBackgroundColor(Color.WHITE);
            row.setOnLongClickListener(v -> {
                if (engine.removeUserWord(text)) {
                    Toast.makeText(this, "已删除 " + text, Toast.LENGTH_SHORT).show();
                    refreshWords();
                }
                return true;
            });
            wordsList.addView(row);
        }
    }

    private void refreshPhrases() {
        phrasesList.removeAllViews();
        String[] phrases = engine.quickPhrases();
        if (phrases.length == 0) {
            TextView empty = new TextView(this);
            empty.setText("暂无快捷短语");
            empty.setTextColor(Color.rgb(107, 114, 128));
            empty.setTextSize(13);
            empty.setPadding(dp(4), dp(8), dp(4), dp(8));
            phrasesList.addView(empty);
            return;
        }
        for (String entry : phrases) {
            String[] parts = entry.split("\t", 2);
            final String text = parts.length > 1 ? parts[1] : entry;
            String code = parts[0];
            TextView row = new TextView(this);
            row.setText("[" + code + "]  " + text);
            row.setTextSize(15);
            row.setTextColor(Color.rgb(31, 41, 55));
            row.setPadding(dp(8), dp(12), dp(8), dp(12));
            row.setBackgroundColor(Color.WHITE);
            row.setOnLongClickListener(v -> {
                engine.removeQuickPhrase(text);
                savePhrases();
                refreshPhrases();
                return true;
            });
            phrasesList.addView(row);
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

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
