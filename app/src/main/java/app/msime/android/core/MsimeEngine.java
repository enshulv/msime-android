package app.msime.android.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Thin Java wrapper around the native C++ input engine (libmsime.so).
 * All composition / candidate / learning logic lives in the C++ engine; the
 * Android shell only renders state and forwards key events.
 */
public final class MsimeEngine implements AutoCloseable {
    // Option ids shared with engine/src/capi.cpp
    public static final int OPT_JIANPIN = 1;
    public static final int OPT_SENTENCE = 2;
    public static final int OPT_PREFIX_COMPLETION = 3;
    public static final int OPT_ENGLISH_MIX = 4;
    public static final int OPT_MIXED_EMOJI = 5;
    public static final int OPT_MIXED_KAOMOJI = 6;
    public static final int OPT_MIXED_DATE_TIME = 7;
    public static final int OPT_MIXED_QUICK_PHRASE = 8;
    public static final int OPT_V_MODE = 9;
    public static final int OPT_LEARNING = 10;
    public static final int OPT_CHINESE_PUNCTUATION = 11;
    public static final int OPT_FULL_WIDTH = 12;
    public static final int OPT_TRADITIONAL = 13;
    public static final int OPT_PAIRED_PUNCTUATION = 14;
    public static final int OPT_UPPERCASE_LITERAL = 15;
    public static final int OPT_NINE_KEY_ENGLISH = 16;
    public static final int OPT_HELPCODE = 17;

    public static final int SCHEME_QUANPIN = 0;
    public static final int SCHEME_SHUANGPIN = 1;
    public static final int SCHEME_NINE_KEY = 2;
    public static final int SCHEME_WUBI = 3;
    public static final int SCHEME_ZHUYIN = 4;

    public static final int MODE_CHINESE = 0;
    public static final int MODE_ENGLISH = 1;
    public static final int MODE_JAPANESE = 2;

    public static final int GRID_NINE_KEY = 0;
    public static final int GRID_FOURTEEN_KEY = 1;
    public static final int GRID_EIGHTEEN_KEY = 2;

    public static final class Candidate {
        public final String text;
        public final String annotation;
        public final String source;
        public final int consumed;

        Candidate(String text, String annotation, String source, int consumed) {
            this.text = text;
            this.annotation = annotation;
            this.source = source;
            this.consumed = consumed;
        }
    }

    private long nativeHandle;

    static {
        System.loadLibrary("msime");
    }

    public MsimeEngine() {
        nativeHandle = nativeCreate();
    }

    public synchronized boolean init(String pinyinDict, String englishDict, String userDict) {
        return nativeInit(nativeHandle, pinyinDict, englishDict, userDict);
    }

    public synchronized boolean loadWubi(String wubiDict) { return nativeLoadWubi(nativeHandle, wubiDict); }
    public synchronized boolean loadZhuyin(String zhuyinDict) { return nativeLoadZhuyin(nativeHandle, zhuyinDict); }
    public synchronized boolean setHelpcode(String helpcodePath) { return nativeSetHelpcode(nativeHandle, helpcodePath); }
    public synchronized void setScheme(int scheme) { nativeSetScheme(nativeHandle, scheme); }
    public synchronized void setShuangpin(int index) { nativeSetShuangpin(nativeHandle, index); }
    public synchronized void setGrid(int grid) { nativeSetGrid(nativeHandle, grid); }
    public synchronized void setMode(int mode) { nativeSetMode(nativeHandle, mode); }
    public synchronized void setFuzzy(int rules) { nativeSetFuzzy(nativeHandle, rules); }
    public synchronized void setOption(int option, boolean value) { nativeSetOption(nativeHandle, option, value); }
    public synchronized boolean getOption(int option) { return nativeGetOption(nativeHandle, option); }

    public synchronized boolean inputLetter(char ch) { return nativeInputLetter(nativeHandle, ch); }
    public synchronized boolean inputDigit(char ch) { return nativeInputDigit(nativeHandle, ch); }
    public synchronized void setRaw(String raw) { nativeSetRaw(nativeHandle, raw); }
    public synchronized boolean backspace() { return nativeBackspace(nativeHandle); }
    public synchronized void clear() { nativeClear(nativeHandle); }
    public synchronized String preedit() { return nativePreedit(nativeHandle); }
    public synchronized String raw() { return nativeRaw(nativeHandle); }
    public synchronized boolean composing() { return nativeComposing(nativeHandle); }

    public synchronized List<Candidate> candidates() {
        String[] raw = nativeCandidates(nativeHandle);
        List<Candidate> list = new ArrayList<>(raw.length);
        for (String entry : raw) {
            String[] parts = entry.split("\u001f", -1);
            String text = parts.length > 0 ? parts[0] : "";
            String annotation = parts.length > 1 ? parts[1] : "";
            String source = parts.length > 2 ? parts[2] : "";
            int consumed = 0;
            if (parts.length > 3) {
                try { consumed = Integer.parseInt(parts[3]); } catch (NumberFormatException ignored) {}
            }
            list.add(new Candidate(text, annotation, source, consumed));
        }
        return list;
    }

    public synchronized String select(int index) { return nativeSelect(nativeHandle, index); }
    public synchronized String commitRaw() { return nativeCommitRaw(nativeHandle); }
    public synchronized String space() { return nativeSpace(nativeHandle); }
    public synchronized boolean deleteCandidate(String text) { return nativeDeleteCandidate(nativeHandle, text); }
    public synchronized boolean pinCandidate(String text) { return nativePinCandidate(nativeHandle, text); }
    public synchronized boolean addUserWord(String key, String text) { return nativeAddUserWord(nativeHandle, key, text); }
    public synchronized String punctuation(char ch) { return nativePunctuation(nativeHandle, ch); }
    public synchronized String closingPair(char ch) { return nativeClosingPair(nativeHandle, ch); }
    public synchronized void saveUserDictionary() { nativeSaveUserDictionary(nativeHandle); }
    public synchronized void setContext(String context) { nativeSetContext(nativeHandle, context); }

    public synchronized void addQuickPhrase(String code, String text) { nativeAddQuickPhrase(nativeHandle, code, text); }
    public synchronized String[] quickPhrases() { return nativeQuickPhrases(nativeHandle); }
    public synchronized boolean removeQuickPhrase(String text) { return nativeRemoveQuickPhrase(nativeHandle, text); }
    public synchronized String[] userWords() { return nativeUserWords(nativeHandle); }
    public synchronized boolean removeUserWord(String text) { return nativeRemoveUserWord(nativeHandle, text); }

    public synchronized String[] queryEmoji(String keyword, int limit) { return nativeQueryEmoji(nativeHandle, keyword, limit); }
    public synchronized String[] queryKaomoji(String keyword, int limit) { return nativeQueryKaomoji(nativeHandle, keyword, limit); }
    public synchronized String[] querySymbols(String keyword, int limit) { return nativeQuerySymbols(nativeHandle, keyword, limit); }
    public synchronized int emojiCategoryCount() { return nativeEmojiCategoryCount(); }
    public synchronized String emojiCategoryName(int index) { return nativeEmojiCategoryName(index); }
    public synchronized String[] queryEmojiCategory(int category, int limit) {
        return nativeQueryEmojiCategory(nativeHandle, category, limit);
    }
    public synchronized int symbolGroupCount() { return nativeSymbolGroupCount(); }
    public synchronized String symbolGroupName(int group) { return nativeSymbolGroupName(group); }
    public synchronized String[] symbolGroupItems(int group) { return nativeSymbolGroupItems(group); }

    @Override
    public synchronized void close() {
        if (nativeHandle != 0) {
            nativeDestroy(nativeHandle);
            nativeHandle = 0;
        }
    }

    private static native long nativeCreate();
    private static native void nativeDestroy(long handle);
    private static native boolean nativeInit(long handle, String pinyin, String english, String user);
    private static native boolean nativeLoadWubi(long handle, String path);
    private static native boolean nativeLoadZhuyin(long handle, String path);
    private static native boolean nativeSetHelpcode(long handle, String path);
    private static native void nativeSetScheme(long handle, int scheme);
    private static native void nativeSetShuangpin(long handle, int index);
    private static native void nativeSetGrid(long handle, int grid);
    private static native void nativeSetMode(long handle, int mode);
    private static native void nativeSetFuzzy(long handle, int rules);
    private static native void nativeSetOption(long handle, int option, boolean value);
    private static native boolean nativeGetOption(long handle, int option);
    private static native boolean nativeInputLetter(long handle, char ch);
    private static native boolean nativeInputDigit(long handle, char ch);
    private static native void nativeSetRaw(long handle, String raw);
    private static native boolean nativeBackspace(long handle);
    private static native void nativeClear(long handle);
    private static native String nativePreedit(long handle);
    private static native String nativeRaw(long handle);
    private static native boolean nativeComposing(long handle);
    private static native String[] nativeCandidates(long handle);
    private static native String nativeSelect(long handle, int index);
    private static native String nativeCommitRaw(long handle);
    private static native String nativeSpace(long handle);
    private static native boolean nativeDeleteCandidate(long handle, String text);
    private static native boolean nativePinCandidate(long handle, String text);
    private static native boolean nativeAddUserWord(long handle, String key, String text);
    private static native String nativePunctuation(long handle, char ch);
    private static native String nativeClosingPair(long handle, char ch);
    private static native void nativeSaveUserDictionary(long handle);
    private static native void nativeSetContext(long handle, String context);
    private static native void nativeAddQuickPhrase(long handle, String code, String text);
    private static native String[] nativeQuickPhrases(long handle);
    private static native boolean nativeRemoveQuickPhrase(long handle, String text);
    private static native String[] nativeUserWords(long handle);
    private static native boolean nativeRemoveUserWord(long handle, String text);
    private static native String[] nativeQueryEmoji(long handle, String keyword, int limit);
    private static native String[] nativeQueryKaomoji(long handle, String keyword, int limit);
    private static native String[] nativeQuerySymbols(long handle, String keyword, int limit);
    private static native int nativeEmojiCategoryCount();
    private static native String nativeEmojiCategoryName(int index);
    private static native String[] nativeQueryEmojiCategory(long handle, int category, int limit);
    private static native int nativeSymbolGroupCount();
    private static native String nativeSymbolGroupName(int group);
    private static native String[] nativeSymbolGroupItems(int group);
}
