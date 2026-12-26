// JNI bridge between the Android app (app.msime.android.core.MsimeEngine) and
// the C++ input engine (engine/src/capi.cpp).
#include <jni.h>

#include <string>
#include <vector>

#include "candidate_entry.h"
#include "jni/support.h"
#include "msime/capi/correction.h"

using namespace msime_jni;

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

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeInputLetter(JNIEnv *env, jobject, jlong handle,
                                                                                    jchar ch) {
    if (ch > 0x7f) return nullptr;
    MsimeSession *session = session_of(handle);
    if (!msime_input_letter(session, static_cast<char>(ch))) return nullptr;
    return utf8_to_jstring(env, msime_key_commit(session));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeInputLetterAsTyped(JNIEnv *env, jobject,
                                                                                           jlong handle, jchar ch) {
    MsimeSession *session = session_of(handle);
    if (!msime_input_letter_as_typed(session, static_cast<char>(ch))) return nullptr;
    return utf8_to_jstring(env, msime_key_commit(session));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeInputDigit(JNIEnv *env, jobject, jlong handle,
                                                                                   jchar ch) {
    if (ch > 0x7f) return nullptr;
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
                                       msime_candidate_source(session, i), msime_candidate_consumed(session, i),
                                       msime_candidate_marked(session, i) != 0);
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

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeSelectHan(JNIEnv *env, jobject, jlong handle,
                                                                                  jint index, jboolean last) {
    return utf8_to_jstring(env, msime_select_han(session_of(handle), index, last == JNI_TRUE ? 1 : 0));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeCommitRaw(JNIEnv *env, jobject, jlong handle) {
    return utf8_to_jstring(env, msime_commit_raw(session_of(handle)));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeSpace(JNIEnv *env, jobject, jlong handle) {
    return utf8_to_jstring(env, msime_space(session_of(handle)));
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeSetContext(JNIEnv *env, jobject, jlong handle,
                                                                                jstring context) {
    std::string value = jstring_to_utf8(env, context);
    msime_set_context(session_of(handle), value.c_str());
}

} // extern "C"
