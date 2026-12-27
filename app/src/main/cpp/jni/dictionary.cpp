#include "support.h"

#include "msime/capi/dictionary.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_DictionaryNative_nativeBrowse(JNIEnv *env, jclass, jlong handle,
                                                                                      jint kind, jstring query,
                                                                                      jint offset, jint limit) {
    const std::string wanted = jstring_to_utf8(env, query);
    return utf8_to_jstring(env, msime_dictionary_browse(session_of(handle), kind, wanted.c_str(), offset, limit));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_DictionaryNative_nativeSave(JNIEnv *env, jclass, jlong handle,
                                                                                    jint kind, jstring oldKey,
                                                                                    jstring oldText, jstring word,
                                                                                    jstring typed, jlong weight) {
    const std::string old_key = jstring_to_utf8(env, oldKey);
    const std::string old_text = jstring_to_utf8(env, oldText);
    const std::string entry = jstring_to_utf8(env, word);
    const std::string reading = jstring_to_utf8(env, typed);
    return utf8_to_jstring(env, msime_dictionary_save(session_of(handle), kind, oldKey ? old_key.c_str() : nullptr,
                                                      oldText ? old_text.c_str() : nullptr, entry.c_str(),
                                                      reading.c_str(), weight));
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_DictionaryNative_nativeDelete(JNIEnv *env, jclass, jlong handle,
                                                                                   jint kind, jstring key,
                                                                                   jstring text) {
    const std::string k = jstring_to_utf8(env, key);
    const std::string t = jstring_to_utf8(env, text);
    return msime_dictionary_delete(session_of(handle), kind, k.c_str(), t.c_str());
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_DictionaryNative_nativeExport(JNIEnv *env, jclass, jlong handle,
                                                                                      jint kind) {
    return utf8_to_jstring(env, msime_dictionary_export(session_of(handle), kind));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_DictionaryNative_nativeImport(JNIEnv *env, jclass, jlong handle,
                                                                                      jint kind, jstring content,
                                                                                      jboolean annotate) {
    const std::string text = jstring_to_utf8(env, content);
    return utf8_to_jstring(env, msime_dictionary_import(session_of(handle), kind, text.c_str(), annotate ? 1 : 0));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_DictionaryNative_nativeBrowsePhrases(
    JNIEnv *env, jclass, jlong handle, jstring query, jboolean wholeCode, jint offset, jint limit) {
    const std::string wanted = jstring_to_utf8(env, query);
    return utf8_to_jstring(env,
                           msime_phrase_browse(session_of(handle), wanted.c_str(), wholeCode ? 1 : 0, offset, limit));
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_DictionaryNative_nativeSavePhrase(JNIEnv *env, jclass,
                                                                                       jlong handle, jstring oldCode,
                                                                                       jstring oldText, jstring code,
                                                                                       jstring text, jlong weight,
                                                                                       jboolean weighted) {
    const std::string old_code = jstring_to_utf8(env, oldCode);
    const std::string old_text = jstring_to_utf8(env, oldText);
    const std::string c = jstring_to_utf8(env, code);
    const std::string t = jstring_to_utf8(env, text);
    const char *before_code = oldCode ? old_code.c_str() : nullptr;
    const char *before_text = oldText ? old_text.c_str() : nullptr;
    if (!weighted) {
        return msime_phrase_save_unweighted(session_of(handle), before_code, before_text, c.c_str(), t.c_str());
    }
    return msime_phrase_save(session_of(handle), before_code, before_text, c.c_str(), t.c_str(), weight);
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_DictionaryNative_nativeDeletePhrase(JNIEnv *env, jclass,
                                                                                         jlong handle, jstring code,
                                                                                         jstring text) {
    const std::string c = jstring_to_utf8(env, code);
    const std::string t = jstring_to_utf8(env, text);
    return msime_phrase_delete(session_of(handle), c.c_str(), t.c_str());
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_DictionaryNative_nativeExportPhrases(JNIEnv *env, jclass,
                                                                                             jlong handle) {
    return utf8_to_jstring(env, msime_phrase_export(session_of(handle)));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_DictionaryNative_nativeImportPhrases(JNIEnv *env, jclass,
                                                                                             jlong handle,
                                                                                             jstring content) {
    const std::string text = jstring_to_utf8(env, content);
    return utf8_to_jstring(env, msime_phrase_import(session_of(handle), text.c_str()));
}

} // extern "C"
