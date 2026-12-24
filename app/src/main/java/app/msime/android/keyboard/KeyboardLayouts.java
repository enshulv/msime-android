/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 * Long-press alternate key presets adapted from fcitx5-android PopupPreset.kt.
 */
package app.msime.android.keyboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Keyboard key model and layouts (Gboard-style 26-key, nine-key, Dachen zhuyin, symbols). */
public final class KeyboardLayouts {

    public static final int ACTION_TAP = 0;
    public static final int ACTION_LONG_PRESS = 1;
    public static final int ACTION_SWIPE_UP = 2;
    public static final int ACTION_SWIPE_LEFT = 3;
    public static final int ACTION_SWIPE_RIGHT = 4;
    public static final int ACTION_SWIPE_DOWN = 5;

    public static final class Key {
        public final String label;
        public final String subLabel;
        public final String code;   // action code understood by the service
        public final float weight;
        public final boolean function;
        public final String icon;   // "", "shift", "delete", "enter", "globe"

        public Key(String label, String subLabel, String code, float weight, boolean function, String icon) {
            this.label = label;
            this.subLabel = subLabel;
            this.code = code;
            this.weight = weight;
            this.function = function;
            this.icon = icon == null ? "" : icon;
        }

        public Key(String label, String subLabel, String code, float weight, boolean function) {
            this(label, subLabel, code, weight, function, "");
        }

        public Key(String label, String code) {
            this(label, "", code, 1f, false, "");
        }

        public Key(String label, String subLabel, String code) {
            this(label, subLabel, code, 1f, false, "");
        }

        public Key(String label, String code, float weight, boolean function) {
            this(label, "", code, weight, function, "");
        }

        public static Key fn(String label, String code, float weight) {
            return new Key(label, "", code, weight, true, "");
        }

        public static Key icon(String icon, String code, float weight, boolean function) {
            return new Key("", "", code, weight, function, icon);
        }
    }

    /** Gboard 26-key QWERTY (measured from the real-device screenshots):
     *  row1 digits 1-0, row2 @ # $ - &amp; - + ( ), row3 ` " . : ; ! ?, Gboard row 4. */
    public static List<List<Key>> qwerty() {
        List<List<Key>> rows = new ArrayList<>();
        String[] digits = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
        String[] top = {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"};
        List<Key> row1 = new ArrayList<>();
        for (int i = 0; i < top.length; i++) {
            row1.add(new Key(top[i], digits[i], "letter:" + top[i], 1f, false, ""));
        }
        rows.add(row1);

        String[] mid = {"a", "s", "d", "f", "g", "h", "j", "k", "l"};
        String[] midHints = {"@", "#", "$", "-", "&", "-", "+", "(", ")"};
        List<Key> row2 = new ArrayList<>();
        for (int i = 0; i < mid.length; i++) {
            row2.add(new Key(mid[i], midHints[i], "letter:" + mid[i], 1f, false, ""));
        }
        rows.add(row2);

        String[] low = {"z", "x", "c", "v", "b", "n", "m"};
        String[] lowHints = {"`", "\"", ".", ":", ";", "!", "?"};
        List<Key> row3 = new ArrayList<>();
        row3.add(Key.icon("shift", "shift", 55f / 35f, true));
        for (int i = 0; i < low.length; i++) {
            row3.add(new Key(low[i], lowHints[i], "letter:" + low[i], 1f, false, ""));
        }
        row3.add(Key.icon("delete", "delete", 55f / 35f, true));
        rows.add(row3);

        // Gboard row 4: ?123 (circle), emoji/comma, globe, space, period, enter (circle).
        rows.add(row(
                new Key("?123", "", "symbols", 55f / 35f, true, "circle"),
                new Key("，", "", "punct:,", 1f, true, "emoji_comma"),
                Key.icon("globe", "lang", 1f, false),
                new Key("拼音", "", "space", 157f / 35f, false, ""),
                new Key("。", "", "punct:.", 1f, true, ""),
                Key.icon("enter", "enter", 55f / 35f, false)));
        return rows;
    }

    /** Gboard-style nine-key phone pad (same colors / icons as the 26-key). */
    public static List<List<Key>> nineKey() {
        List<List<Key>> rows = new ArrayList<>();
        rows.add(row(
                new Key("1", "，。?!", "nine:1", 1f, false),
                new Key("2", "abc", "nine:2", 1f, false),
                new Key("3", "def", "nine:3", 1f, false)));
        rows.add(row(
                new Key("4", "ghi", "nine:4", 1f, false),
                new Key("5", "jkl", "nine:5", 1f, false),
                new Key("6", "mno", "nine:6", 1f, false)));
        rows.add(row(
                new Key("7", "pqrs", "nine:7", 1f, false),
                new Key("8", "tuv", "nine:8", 1f, false),
                new Key("9", "wxyz", "nine:9", 1f, false)));
        rows.add(row(
                new Key("词", "", "lang", 1.2f, true, ""),
                new Key("0", "空格", "nine:0", 1f, false),
                Key.icon("delete", "delete", 1.2f, true)));
        rows.add(row(
                new Key("?123", "", "symbols", 1.4f, true, "circle"),
                Key.icon("globe", "lang", 1f, false),
                new Key("空格", "", "space", 3.2f, false, ""),
                new Key("。", "", "punct:.", 1f, true, ""),
                Key.icon("enter", "enter", 1.4f, false)));
        return rows;
    }

    private static final String[][] ZHUYIN_ROWS = {
            {"1", "ㄅ"}, {"2", "ㄉ"}, {"3", "ˇ"}, {"4", "ˋ"}, {"5", "ㄓ"}, {"6", "ˊ"},
            {"7", "˙"}, {"8", "ㄚ"}, {"9", "ㄞ"}, {"0", "ㄢ"}, {"-", "ㄦ"}};
    private static final String[][] ZHUYIN_ROW2 = {
            {"q", "ㄆ"}, {"w", "ㄊ"}, {"e", "ㄍ"}, {"r", "ㄐ"}, {"t", "ㄔ"}, {"y", "ㄗ"},
            {"u", "ㄧ"}, {"i", "ㄛ"}, {"o", "ㄟ"}, {"p", "ㄣ"}};
    private static final String[][] ZHUYIN_ROW3 = {
            {"a", "ㄇ"}, {"s", "ㄋ"}, {"d", "ㄎ"}, {"f", "ㄑ"}, {"g", "ㄕ"}, {"h", "ㄘ"},
            {"j", "ㄨ"}, {"k", "ㄜ"}, {"l", "ㄠ"}, {";", "ㄤ"}};
    private static final String[][] ZHUYIN_ROW4 = {
            {"z", "ㄈ"}, {"x", "ㄌ"}, {"c", "ㄏ"}, {"v", "ㄒ"}, {"b", "ㄖ"}, {"n", "ㄙ"},
            {"m", "ㄩ"}, {",", "ㄝ"}, {".", "ㄡ"}, {"/", "ㄥ"}};

    /** Dachen (大千) bopomofo keyboard: four phonetic rows + function row. */
    public static List<List<Key>> zhuyin() {
        List<List<Key>> rows = new ArrayList<>();
        rows.add(row(zhuyinKeys(ZHUYIN_ROWS)));
        rows.add(row(zhuyinKeys(ZHUYIN_ROW2)));
        rows.add(row(zhuyinKeys(ZHUYIN_ROW3)));
        rows.add(row(zhuyinKeys(ZHUYIN_ROW4)));
        rows.add(row(
                Key.fn("中/英", "lang", 1.2f),
                Key.fn("符", "symbols", 1.1f),
                new Key("空格", "space", 3.4f, true),
                Key.icon("enter", "enter", 1.3f, false),
                Key.icon("delete", "delete", 1.4f, true)));
        return rows;
    }

    private static Key[] zhuyinKeys(String[][] pairs) {
        Key[] keys = new Key[pairs.length];
        for (int i = 0; i < pairs.length; i++) {
            keys[i] = new Key(pairs[i][1], pairs[i][0], "zhuyin:" + pairs[i][0], 1f, false);
        }
        return keys;
    }

    private static Key letter(String ch) {
        return new Key(ch, "letter:" + ch);
    }

    private static List<Key> row(Key... keys) {
        List<Key> list = new ArrayList<>();
        for (Key key : keys) list.add(key);
        return list;
    }

    public static String codeLabel(String code) {
        if (code == null) return "";
        if (code.startsWith("letter:")) return code.substring(7);
        if (code.startsWith("nine:")) return code.substring(5);
        if (code.startsWith("punct:")) return code.substring(6);
        return code;
    }

    /*
     * Long-press alternate keys. Preset derived from fcitx5-android
     * input/popup/PopupPreset.kt (which itself follows fcitx5
     * src/im/keyboard/longpress.cpp), trimmed to the Latin keys used by this
     * keyboard.
     */
    private static final Map<String, String[]> POPUP_PRESET = new HashMap<>();

    static {
        POPUP_PRESET.put("q", new String[]{"Q", "1"});
        POPUP_PRESET.put("w", new String[]{"W", "2"});
        POPUP_PRESET.put("e", new String[]{"E", "ê", "ë", "ē", "é", "ě", "è", "ė", "ę", "ə"});
        POPUP_PRESET.put("r", new String[]{"R", "4"});
        POPUP_PRESET.put("t", new String[]{"T", "5"});
        POPUP_PRESET.put("y", new String[]{"Y", "ÿ", "ұ", "ү", "ӯ", "ў"});
        POPUP_PRESET.put("u", new String[]{"U", "û", "ü", "ū", "ú", "ǔ", "ù"});
        POPUP_PRESET.put("i", new String[]{"I", "î", "ï", "ī", "í", "ǐ", "ì", "į", "ı"});
        POPUP_PRESET.put("o", new String[]{"O", "ô", "ö", "ō", "ó", "ǒ", "ò", "œ", "ø", "õ"});
        POPUP_PRESET.put("p", new String[]{"P", "0"});
        POPUP_PRESET.put("a", new String[]{"A", "â", "ä", "ā", "á", "ǎ", "à", "æ", "ã", "å", "ą"});
        POPUP_PRESET.put("s", new String[]{"S", "ß", "ś", "š", "ş"});
        POPUP_PRESET.put("d", new String[]{"D", "ð"});
        POPUP_PRESET.put("f", new String[]{"F"});
        POPUP_PRESET.put("g", new String[]{"G", "ğ"});
        POPUP_PRESET.put("h", new String[]{"H"});
        POPUP_PRESET.put("j", new String[]{"J"});
        POPUP_PRESET.put("k", new String[]{"K", "[", "{"});
        POPUP_PRESET.put("l", new String[]{"L", "]", "}", "ł"});
        POPUP_PRESET.put("z", new String[]{"Z", "'", "`", "ž", "ź", "ż"});
        POPUP_PRESET.put("x", new String[]{"X", "×"});
        POPUP_PRESET.put("c", new String[]{"C", "ç", "ć", "č"});
        POPUP_PRESET.put("v", new String[]{"V", "¿", "ǖ", "ǘ", "ǚ", "ǜ"});
        POPUP_PRESET.put("b", new String[]{"B", "¡"});
        POPUP_PRESET.put("n", new String[]{"N", "ñ", "ń"});
        POPUP_PRESET.put("m", new String[]{"M", "\\"});
        POPUP_PRESET.put("0", new String[]{"∅", "ⁿ", "⁰"});
        POPUP_PRESET.put("1", new String[]{"¹", "½", "⅓", "¼", "⅕", "⅙", "⅐", "⅛", "⅑", "⅒"});
        POPUP_PRESET.put("2", new String[]{"²", "⅖", "⅔"});
        POPUP_PRESET.put("3", new String[]{"³", "⅗", "¾", "⅜"});
        POPUP_PRESET.put("4", new String[]{"⁴", "⅘"});
        POPUP_PRESET.put("5", new String[]{"⁵", "⅝", "⅚"});
        POPUP_PRESET.put("6", new String[]{"⁶"});
        POPUP_PRESET.put("7", new String[]{"⁷", "⅞"});
        POPUP_PRESET.put("8", new String[]{"⁸"});
        POPUP_PRESET.put("9", new String[]{"⁹"});
        POPUP_PRESET.put(".", new String[]{",", "?", "!", ":", ";", "_", "%", "$", "^", "&"});
        POPUP_PRESET.put("-", new String[]{"—", "–", "·"});
        POPUP_PRESET.put("?", new String[]{"¿", "‽"});
        POPUP_PRESET.put("'", new String[]{"‘", "’", "‚", "›", "‹"});
        POPUP_PRESET.put("!", new String[]{"¡"});
        POPUP_PRESET.put("\"", new String[]{"“", "”", "„", "»", "«"});
        POPUP_PRESET.put("/", new String[]{"÷"});
        POPUP_PRESET.put("#", new String[]{"№"});
        POPUP_PRESET.put("%", new String[]{"‰", "℅"});
        POPUP_PRESET.put("^", new String[]{"↑", "↓", "←", "→"});
        POPUP_PRESET.put("+", new String[]{"±"});
        POPUP_PRESET.put("<", new String[]{"≤", "«", "‹", "⟨"});
        POPUP_PRESET.put("=", new String[]{"∞", "≠", "≈"});
        POPUP_PRESET.put(">", new String[]{"≥", "»", "›", "⟩"});
        POPUP_PRESET.put("$", new String[]{"¢", "€", "£", "¥", "₹", "₽", "₺", "₩", "₱", "₿"});
    }

    /** Alternate keys shown in the long-press popup keyboard, or null if none. */
    public static String[] popupPreset(String label) {
        if (label == null) return null;
        String[] preset = POPUP_PRESET.get(label);
        if (preset != null) return preset;
        return POPUP_PRESET.get(label.toUpperCase());
    }
}
