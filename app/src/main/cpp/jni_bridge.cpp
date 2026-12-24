// JNI bridge between the Android app (app.msime.android.core.MsimeEngine) and
// the C++ input engine (engine/src/capi.cpp).
#include <jni.h>

#include <string>
#include <vector>

#include "candidate_entry.h"
#include "msime/capi.h"
#include "msime/utf8.h"

namespace {

std::string jstring_to_utf8(JNIEnv *env, jstring value) {
    if (!value) return {};
    const jchar *units = env->GetStringChars(value, nullptr);
    if (!units) return {};
    const std::u16string_view view(reinterpret_cast<const char16_t *>(units), env->GetStringLength(value));
    std::string result = msime::utf16_to_utf8(view);
    env->ReleaseStringChars(value, units);
    return result;
}

jstring utf8_to_jstring(JNIEnv *env, const char *value) {
    const std::u16string units = msime::utf8_to_utf16(value ? value : "");
    return env->NewString(reinterpret_cast<const jchar *>(units.data()), static_cast<jsize>(units.size()));
}

MsimeSession *session_of(jlong handle) {
    return reinterpret_cast<MsimeSession *>(handle);
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_app_msime_android_core_MsimeEngine_nativeCreate(JNIEnv *, jobject) {
    return reinterpret_cast<jlong>(msime_create());
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeDestroy(JNIEnv *, jobject, jlong handle) {
    msime_destroy(session_of(handle));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeInit(JNIEnv *env, jobject, jlong handle,
                                                                              jstring pinyin, jstring english,
                                                                              jstring user) {
    std::string p = jstring_to_utf8(env, pinyin);
    std::string e = jstring_to_utf8(env, english);
    std::string u = jstring_to_utf8(env, user);
    return msime_init(session_of(handle), p.c_str(), e.c_str(), u.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeLoadWubi(JNIEnv *env, jobject, jlong handle,
                                                                                  jstring path) {
    std::string p = jstring_to_utf8(env, path);
    return msime_load_wubi_dict(session_of(handle), p.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeLoadZhuyin(JNIEnv *env, jobject, jlong handle,
                                                                                    jstring path) {
    std::string p = jstring_to_utf8(env, path);
    return msime_load_zhuyin_dict(session_of(handle), p.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeSetHelpcode(JNIEnv *env, jobject, jlong handle,
                                                                                     jstring path) {
    std::string p = jstring_to_utf8(env, path);
    return msime_set_helpcode(session_of(handle), p.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeSetScheme(JNIEnv *, jobject, jlong handle,
                                                                               jint scheme) {
    msime_set_scheme(session_of(handle), scheme);
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeSetShuangpin(JNIEnv *, jobject, jlong handle,
                                                                                  jint index) {
    msime_set_shuangpin(session_of(handle), index);
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeSetGrid(JNIEnv *, jobject, jlong handle,
                                                                             jint grid) {
    msime_set_grid(session_of(handle), grid);
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeSetMode(JNIEnv *, jobject, jlong handle,
                                                                             jint mode) {
    msime_set_mode(session_of(handle), mode);
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeSetFuzzy(JNIEnv *, jobject, jlong handle,
                                                                              jint rules) {
    msime_set_fuzzy(session_of(handle), static_cast<unsigned>(rules));
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeSetOption(JNIEnv *, jobject, jlong handle,
                                                                               jint option, jboolean value) {
    msime_set_option(session_of(handle), option, value ? 1 : 0);
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeGetOption(JNIEnv *, jobject, jlong handle,
                                                                                   jint option) {
    return msime_get_option(session_of(handle), option) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeSetOptionByKey(JNIEnv *env, jobject,
                                                                                        jlong handle, jstring key,
                                                                                        jint value) {
    std::string k = jstring_to_utf8(env, key);
    return msime_set_option_by_key(session_of(handle), k.c_str(), value) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeGetOptionByKey(JNIEnv *env, jobject,
                                                                                        jlong handle, jstring key,
                                                                                        jintArray out) {
    std::string k = jstring_to_utf8(env, key);
    int value = 0;
    if (!msime_get_option_by_key(session_of(handle), k.c_str(), &value)) return JNI_FALSE;
    const jint result = value;
    env->SetIntArrayRegion(out, 0, 1, &result);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeSetOptionText(JNIEnv *env, jobject,
                                                                                       jlong handle, jstring key,
                                                                                       jstring value) {
    std::string k = jstring_to_utf8(env, key);
    std::string v = jstring_to_utf8(env, value);
    return msime_set_option_text_by_key(session_of(handle), k.c_str(), v.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeGetOptionText(JNIEnv *env, jobject,
                                                                                      jlong handle, jstring key) {
    std::string k = jstring_to_utf8(env, key);
    const char *value = msime_get_option_text_by_key(session_of(handle), k.c_str());
    return value ? utf8_to_jstring(env, value) : nullptr;
}

JNIEXPORT jlong JNICALL Java_app_msime_android_core_MsimeEngine_nativeCompositionVersion(JNIEnv *, jobject,
                                                                                         jlong handle) {
    return static_cast<jlong>(msime_composition_version(session_of(handle)));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeSubmitCandidate(JNIEnv *env, jobject,
                                                                                         jlong handle, jlong version,
                                                                                         jstring source, jstring text,
                                                                                         jstring annotation,
                                                                                         jint placement) {
    std::string s = jstring_to_utf8(env, source);
    std::string t = jstring_to_utf8(env, text);
    std::string a = jstring_to_utf8(env, annotation);
    return msime_submit_candidate(session_of(handle), static_cast<unsigned long long>(version), s.c_str(), t.c_str(),
                                  a.c_str(), placement)
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeWithdrawCandidate(JNIEnv *env, jobject,
                                                                                           jlong handle, jlong version,
                                                                                           jstring source) {
    std::string value = jstring_to_utf8(env, source);
    return msime_withdraw_candidate(session_of(handle), static_cast<unsigned long long>(version), value.c_str())
               ? JNI_TRUE
               : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeReadingSyllables(JNIEnv *env, jobject,
                                                                                              jlong handle) {
    MsimeSession *session = session_of(handle);
    int count = msime_reading_count(session);
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(count, string_class, nullptr);
    for (int i = 0; i < count; ++i) {
        jstring value = utf8_to_jstring(env, msime_reading_syllable(session, i));
        env->SetObjectArrayElement(array, i, value);
        env->DeleteLocalRef(value);
    }
    return array;
}

JNIEXPORT jbooleanArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeReadingFlags(JNIEnv *env, jobject,
                                                                                           jlong handle) {
    MsimeSession *session = session_of(handle);
    int count = msime_reading_count(session);
    std::vector<jboolean> flags{static_cast<jboolean>(msime_reading_has_helpcode(session)),
                                static_cast<jboolean>(msime_reading_taken_by_mode(session))};
    for (int i = 0; i < count; ++i) flags.push_back(static_cast<jboolean>(msime_reading_syllable_complete(session, i)));
    jbooleanArray array = env->NewBooleanArray(static_cast<jsize>(flags.size()));
    env->SetBooleanArrayRegion(array, 0, static_cast<jsize>(flags.size()), flags.data());
    return array;
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeInputLetter(JNIEnv *env, jobject, jlong handle,
                                                                                    jchar ch) {
    MsimeSession *session = session_of(handle);
    if (!msime_input_letter(session, static_cast<char>(ch))) return nullptr;
    return utf8_to_jstring(env, msime_key_commit(session));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeInputDigit(JNIEnv *env, jobject, jlong handle,
                                                                                   jchar ch) {
    MsimeSession *session = session_of(handle);
    if (!msime_input_digit(session, static_cast<char>(ch))) return nullptr;
    return utf8_to_jstring(env, msime_key_commit(session));
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeSetRaw(JNIEnv *env, jobject, jlong handle,
                                                                            jstring raw) {
    std::string text = jstring_to_utf8(env, raw);
    msime_set_raw(session_of(handle), text.c_str());
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeBackspace(JNIEnv *, jobject, jlong handle) {
    return msime_backspace(session_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeClear(JNIEnv *, jobject, jlong handle) {
    msime_clear(session_of(handle));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativePreedit(JNIEnv *env, jobject, jlong handle) {
    return utf8_to_jstring(env, msime_preedit(session_of(handle)));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeRaw(JNIEnv *env, jobject, jlong handle) {
    return utf8_to_jstring(env, msime_raw(session_of(handle)));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeComposing(JNIEnv *, jobject, jlong handle) {
    return msime_composing(session_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeCandidates(JNIEnv *env, jobject,
                                                                                        jlong handle) {
    MsimeSession *session = session_of(handle);
    int count = msime_candidate_count(session);
    jclass string_class = env->FindClass("java/lang/String");
    std::vector<std::string> fields;
    for (int i = 0; i < count; ++i) {
        msime::append_candidate_fields(fields, msime_candidate_text(session, i), msime_candidate_annotation(session, i),
                                       msime_candidate_source(session, i), msime_candidate_consumed(session, i));
    }
    jobjectArray array = env->NewObjectArray(static_cast<jsize>(fields.size()), string_class, nullptr);
    for (size_t i = 0; i < fields.size(); ++i) {
        jstring value = utf8_to_jstring(env, fields[i].c_str());
        env->SetObjectArrayElement(array, static_cast<jsize>(i), value);
        env->DeleteLocalRef(value);
    }
    return array;
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeSelect(JNIEnv *env, jobject, jlong handle,
                                                                               jint index) {
    return utf8_to_jstring(env, msime_select(session_of(handle), index));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeCommitRaw(JNIEnv *env, jobject, jlong handle) {
    return utf8_to_jstring(env, msime_commit_raw(session_of(handle)));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeSpace(JNIEnv *env, jobject, jlong handle) {
    return utf8_to_jstring(env, msime_space(session_of(handle)));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeDeleteCandidate(JNIEnv *env, jobject,
                                                                                         jlong handle, jstring text) {
    std::string value = jstring_to_utf8(env, text);
    return msime_delete_candidate(session_of(handle), value.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativePinCandidate(JNIEnv *env, jobject,
                                                                                      jlong handle, jstring text) {
    std::string value = jstring_to_utf8(env, text);
    return msime_pin_candidate(session_of(handle), value.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeAddUserWord(JNIEnv *env, jobject, jlong handle,
                                                                                     jstring key, jstring text) {
    std::string k = jstring_to_utf8(env, key);
    std::string t = jstring_to_utf8(env, text);
    return msime_user_add_word(session_of(handle), k.c_str(), t.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativePunctuation(JNIEnv *env, jobject, jlong handle,
                                                                                    jchar ch) {
    return utf8_to_jstring(env, msime_punctuation(session_of(handle), static_cast<char>(ch)));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeClosingPair(JNIEnv *env, jobject, jlong handle,
                                                                                    jchar ch) {
    return utf8_to_jstring(env, msime_closing_pair(session_of(handle), static_cast<char>(ch)));
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeSaveUserDictionary(JNIEnv *, jobject,
                                                                                        jlong handle) {
    msime_save_user_dictionary(session_of(handle));
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeSetContext(JNIEnv *env, jobject, jlong handle,
                                                                                jstring context) {
    std::string value = jstring_to_utf8(env, context);
    msime_set_context(session_of(handle), value.c_str());
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeAddQuickPhrase(JNIEnv *env, jobject, jlong handle,
                                                                                    jstring code, jstring text) {
    std::string c = jstring_to_utf8(env, code);
    std::string t = jstring_to_utf8(env, text);
    msime_add_quick_phrase(session_of(handle), c.c_str(), t.c_str());
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeQuickPhrases(JNIEnv *env, jobject,
                                                                                          jlong handle) {
    MsimeSession *session = session_of(handle);
    int count = msime_quick_phrase_count(session);
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(count, string_class, nullptr);
    for (int i = 0; i < count; ++i) {
        std::string entry = msime_quick_phrase_code(session, i);
        entry += '\t';
        entry += msime_quick_phrase_text(session, i);
        jstring value = utf8_to_jstring(env, entry.c_str());
        env->SetObjectArrayElement(array, i, value);
        env->DeleteLocalRef(value);
    }
    return array;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeRemoveQuickPhrase(JNIEnv *env, jobject,
                                                                                           jlong handle, jstring text) {
    std::string value = jstring_to_utf8(env, text);
    return msime_remove_quick_phrase(session_of(handle), value.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeUserWords(JNIEnv *env, jobject,
                                                                                       jlong handle) {
    MsimeSession *session = session_of(handle);
    int count = msime_user_word_count(session);
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(count, string_class, nullptr);
    for (int i = 0; i < count; ++i) {
        std::string entry = msime_user_word_key(session, i);
        entry += '\t';
        entry += msime_user_word_text(session, i);
        entry += '\t';
        entry += std::to_string(msime_user_word_weight(session, i));
        jstring value = utf8_to_jstring(env, entry.c_str());
        env->SetObjectArrayElement(array, i, value);
        env->DeleteLocalRef(value);
    }
    return array;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeRemoveUserWord(JNIEnv *env, jobject,
                                                                                        jlong handle, jstring text) {
    std::string value = jstring_to_utf8(env, text);
    return msime_user_remove_word(session_of(handle), value.c_str()) ? JNI_TRUE : JNI_FALSE;
}

namespace {
jobjectArray local_results_to_array(JNIEnv *env, MsimeSession *session) {
    int count = msime_local_result_count(session);
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(count, string_class, nullptr);
    for (int i = 0; i < count; ++i) {
        std::string entry = msime_local_result_text(session, i);
        entry += '\x1f';
        entry += msime_local_result_annotation(session, i);
        jstring value = utf8_to_jstring(env, entry.c_str());
        env->SetObjectArrayElement(array, i, value);
        env->DeleteLocalRef(value);
    }
    return array;
}
} // namespace

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeQueryEmoji(JNIEnv *env, jobject,
                                                                                        jlong handle, jstring keyword,
                                                                                        jint limit) {
    std::string kw = jstring_to_utf8(env, keyword);
    MsimeSession *session = session_of(handle);
    msime_query_emoji(session, kw.c_str(), limit);
    return local_results_to_array(env, session);
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeQueryKaomoji(JNIEnv *env, jobject,
                                                                                          jlong handle, jstring keyword,
                                                                                          jint limit) {
    std::string kw = jstring_to_utf8(env, keyword);
    MsimeSession *session = session_of(handle);
    msime_query_kaomoji(session, kw.c_str(), limit);
    return local_results_to_array(env, session);
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeQuerySymbols(JNIEnv *env, jobject,
                                                                                          jlong handle, jstring keyword,
                                                                                          jint limit) {
    std::string kw = jstring_to_utf8(env, keyword);
    MsimeSession *session = session_of(handle);
    msime_query_symbols(session, kw.c_str(), limit);
    return local_results_to_array(env, session);
}

JNIEXPORT jint JNICALL Java_app_msime_android_core_MsimeEngine_nativeEmojiCategoryCount(JNIEnv *, jobject) {
    return msime_emoji_category_count();
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeEmojiCategoryName(JNIEnv *env, jobject,
                                                                                          jint index) {
    return utf8_to_jstring(env, msime_emoji_category_name(index));
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeQueryEmojiCategory(JNIEnv *env, jobject,
                                                                                                jlong handle,
                                                                                                jint category,
                                                                                                jint limit) {
    MsimeSession *session = session_of(handle);
    msime_query_emoji_category(session, category, limit);
    return local_results_to_array(env, session);
}

JNIEXPORT jint JNICALL Java_app_msime_android_core_MsimeEngine_nativeSymbolGroupCount(JNIEnv *, jobject) {
    return msime_symbol_group_count();
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeSymbolGroupName(JNIEnv *env, jobject,
                                                                                        jint group) {
    return utf8_to_jstring(env, msime_symbol_group_name(group));
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeSymbolGroupItems(JNIEnv *env, jobject,
                                                                                              jint group) {
    int count = msime_symbol_group_size(group);
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(count, string_class, nullptr);
    for (int i = 0; i < count; ++i) {
        jstring value = utf8_to_jstring(env, msime_symbol_group_item(group, i));
        env->SetObjectArrayElement(array, i, value);
        env->DeleteLocalRef(value);
    }
    return array;
}

} // extern "C"
