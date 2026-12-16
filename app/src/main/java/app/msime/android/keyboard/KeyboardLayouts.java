package app.msime.android.keyboard;

import java.util.ArrayList;
import java.util.List;

/** Keyboard key model and layout definitions (26-key, nine-key, symbols). */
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

        public Key(String label, String subLabel, String code, float weight, boolean function) {
            this.label = label;
            this.subLabel = subLabel;
            this.code = code;
            this.weight = weight;
            this.function = function;
        }

        public Key(String label, String code) {
            this(label, "", code, 1f, false);
        }

        public Key(String label, String subLabel, String code) {
            this(label, subLabel, code, 1f, false);
        }

        public Key(String label, String code, float weight, boolean function) {
            this(label, "", code, weight, function);
        }

        public static Key fn(String label, String code, float weight) {
            return new Key(label, "", code, weight, true);
        }
    }

    public static List<List<Key>> qwerty() {
        List<List<Key>> rows = new ArrayList<>();
        rows.add(row(letter("q"), letter("w"), letter("e"), letter("r"), letter("t"),
                letter("y"), letter("u"), letter("i"), letter("o"), letter("p")));
        rows.add(row(letter("a"), letter("s"), letter("d"), letter("f"), letter("g"),
                letter("h"), letter("j"), letter("k"), letter("l")));
        rows.add(row(
                Key.fn("⇧", "shift", 1.4f),
                letter("z"), letter("x"), letter("c"), letter("v"), letter("b"), letter("n"), letter("m"),
                Key.fn("⌫", "delete", 1.6f)));
        rows.add(row(
                Key.fn("符", "symbols", 1.2f),
                Key.fn("中/英", "lang", 1.3f),
                new Key("，", "punct:,", 1f, false),
                new Key("空格", "space", 3.6f, true),
                new Key("。", "punct:.", 1f, false),
                Key.fn("⏎", "enter", 1.4f)));
        return rows;
    }

    public static List<List<Key>> nineKey() {
        List<List<Key>> rows = new ArrayList<>();
        rows.add(row(
                new Key("1", "，。？！", "nine:1", 1f, false),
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
                Key.fn("中/英", "lang", 1.1f),
                new Key("0", "空格", "nine:0", 1f, false),
                Key.fn("⌫", "delete", 1.1f)));
        rows.add(row(
                Key.fn("符", "symbols", 1f),
                Key.fn("剪", "clipboard", 1f),
                Key.fn("😊", "emoji", 1f),
                Key.fn("空格", "space", 2.2f),
                Key.fn("⏎", "enter", 1.2f)));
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
                Key.fn("⏎", "enter", 1.3f),
                Key.fn("⌫", "delete", 1.4f)));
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
}
