package app.msime.android.clipboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Clipboard history persisted in SharedPreferences (base64 encoded entries). */
public final class ClipboardHistory {
    private static final String KEY = "clipboard_history_v1";
    private static final int MAX_ENTRIES = 60;

    private final SharedPreferences prefs;
    private final List<String> entries = new ArrayList<>();

    public ClipboardHistory(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("msime_clipboard", Context.MODE_PRIVATE);
        load();
    }

    private void load() {
        entries.clear();
        String raw = prefs.getString(KEY, "");
        if (raw == null || raw.isEmpty()) return;
        for (String line : raw.split("\n")) {
            if (line.isEmpty()) continue;
            try {
                entries.add(new String(Base64.decode(line, Base64.NO_WRAP), StandardCharsets.UTF_8));
            } catch (Exception ignored) {
            }
        }
    }

    private void save() {
        StringBuilder sb = new StringBuilder();
        for (String entry : entries) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(Base64.encodeToString(entry.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
        }
        prefs.edit().putString(KEY, sb.toString()).apply();
    }

    public void add(String text) {
        if (text == null) return;
        text = text.trim();
        if (text.isEmpty() || text.length() > 20000) return;
        entries.remove(text);
        entries.add(0, text);
        while (entries.size() > MAX_ENTRIES) entries.remove(entries.size() - 1);
        save();
    }

    public List<String> entries() { return new ArrayList<>(entries); }

    public void remove(String text) {
        entries.remove(text);
        save();
    }

    public void clear() {
        entries.clear();
        save();
    }
}
