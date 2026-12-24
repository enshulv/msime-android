/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Pinning / sorting / limits / validation ported from the project's own
 * upstream ../msime crates/client-core/src/clipboard.rs.
 */
package app.msime.android.clipboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Clipboard history persisted in SharedPreferences (base64 encoded entries). */
public final class ClipboardHistory {

    public static final class Entry {
        public final String text;
        public long timestampMs;
        public boolean pinned;

        Entry(String text, long timestampMs, boolean pinned) {
            this.text = text;
            this.timestampMs = timestampMs;
            this.pinned = pinned;
        }
    }

    private static final String KEY = "clipboard_history_v1";
    private static final int MAX_MOBILE_TEXT_CHARACTERS = 10000;
    private static final int DEFAULT_LIMIT = 50;

    private final SharedPreferences prefs;
    private final List<Entry> entries = new ArrayList<>();
    private int limit = DEFAULT_LIMIT;
    private long lastTimestamp = 0L;

    public ClipboardHistory(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("msime_clipboard", Context.MODE_PRIVATE);
        load();
    }

    public void setLimit(int limit) {
        this.limit = limit > 0 ? limit : DEFAULT_LIMIT;
        trim();
        save();
    }

    public int limit() {
        return limit;
    }

    /** Normalizes like ../msime normalize_text(): strip trailing NUL/CR, bound UTF-16 length. */
    public static String normalizeText(String text) {
        if (text == null) return "";
        int end = text.length();
        while (end > 0) {
            char c = text.charAt(end - 1);
            if (c == '\0' || c == '\r') end--;
            else break;
        }
        String result = text.substring(0, end);
        // Bound to MAX_TEXT_UTF16_UNITS (4000) without splitting surrogate pairs.
        int units = 0;
        int cut = result.length();
        for (int i = 0; i < result.length(); ) {
            int cp = result.codePointAt(i);
            int step = Character.charCount(cp);
            units += step;
            if (units > 4000) {
                cut = i;
                break;
            }
            i += step;
        }
        return result.substring(0, cut);
    }

    /** Mobile validation (../msime mobile_text_is_valid). */
    public static boolean isValid(String text) {
        if (text == null) return false;
        if (text.trim().isEmpty()) return false;
        if (text.indexOf('\0') >= 0) return false;
        if (text.codePointCount(0, text.length()) > MAX_MOBILE_TEXT_CHARACTERS) return false;
        return text.getBytes(StandardCharsets.UTF_8).length <= 100_000;
    }

    private void load() {
        entries.clear();
        lastTimestamp = 0L;
        String raw = prefs.getString(KEY, "");
        if (raw == null || raw.isEmpty()) return;
        for (String line : raw.split("\n")) {
            if (line.isEmpty()) continue;
            try {
                String decoded = new String(Base64.decode(line, Base64.NO_WRAP), StandardCharsets.UTF_8);
                String text;
                long timestamp = 0L;
                boolean pinned = false;
                if (decoded.startsWith("P\t") || decoded.startsWith("T\t")) {
                    pinned = decoded.charAt(0) == 'P';
                    String rest = decoded.substring(2);
                    int tab = rest.indexOf('\t');
                    if (tab >= 0) {
                        try {
                            timestamp = Long.parseLong(rest.substring(0, tab));
                        } catch (NumberFormatException ignored) {
                        }
                        text = rest.substring(tab + 1);
                    } else {
                        text = rest;
                    }
                } else {
                    text = decoded;
                }
                if (!isValid(text)) continue;
                entries.add(new Entry(text, timestamp, pinned));
                if (timestamp > lastTimestamp) lastTimestamp = timestamp;
            } catch (Exception ignored) {
            }
        }
        sort();
    }

    private void save() {
        StringBuilder sb = new StringBuilder();
        for (Entry entry : entries) {
            if (sb.length() > 0) sb.append('\n');
            String payload = (entry.pinned ? "P\t" : "T\t") + entry.timestampMs + "\t" + entry.text;
            sb.append(Base64.encodeToString(payload.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
        }
        prefs.edit().putString(KEY, sb.toString()).apply();
    }

    private void sort() {
        Collections.sort(entries, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
                return Long.compare(b.timestampMs, a.timestampMs);
            }
        });
    }

    private void trim() {
        while (entries.size() > limit) {
            int removeIndex = -1;
            for (int i = entries.size() - 1; i >= 0; i--) {
                if (!entries.get(i).pinned) {
                    removeIndex = i;
                    break;
                }
            }
            if (removeIndex < 0) break;
            entries.remove(removeIndex);
        }
    }

    public boolean add(String text) {
        String normalized = normalizeText(text);
        if (!isValid(normalized)) return false;
        long timestamp = Math.max(System.currentTimeMillis(), lastTimestamp + 1);
        lastTimestamp = timestamp;
        int existing = -1;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).text.equals(normalized)) {
                existing = i;
                break;
            }
        }
        if (existing >= 0) {
            Entry entry = entries.remove(existing);
            entry.timestampMs = timestamp;
            entries.add(entry);
        } else {
            entries.add(new Entry(normalized, timestamp, false));
        }
        trim();
        sort();
        save();
        return true;
    }

    public List<String> entries() {
        List<String> list = new ArrayList<>(entries.size());
        for (Entry entry : entries) list.add(entry.text);
        return list;
    }

    public List<Entry> entryList() {
        return new ArrayList<>(entries);
    }

    public boolean remove(String text) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).text.equals(text)) {
                entries.remove(i);
                save();
                return true;
            }
        }
        return false;
    }

    public boolean setPinned(String text, boolean pinned) {
        for (Entry entry : entries) {
            if (entry.text.equals(text)) {
                if (entry.pinned != pinned) {
                    entry.pinned = pinned;
                    sort();
                    save();
                }
                return true;
            }
        }
        return false;
    }

    public boolean isPinned(String text) {
        for (Entry entry : entries) {
            if (entry.text.equals(text)) return entry.pinned;
        }
        return false;
    }

    public void clear() {
        entries.clear();
        save();
    }
}
