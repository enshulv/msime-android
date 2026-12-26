#include "support.h"

#include "msime/capi/japanese.h"

#include <string_view>

using namespace msime_jni;

extern "C" {

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_JapaneseNative_nativeLoadDictionary(JNIEnv *env, jclass,
                                                                                             jlong handle,
                                                                                             jstring path) {
    const std::string file = jstring_to_utf8(env, path);
    return msime_load_japanese_dict(session_of(handle), file.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_JapaneseNative_nativeNotice(JNIEnv *env, jclass, jlong handle) {
    return utf8_to_jstring(env, msime_japanese_notice(session_of(handle)));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_JapaneseNative_nativeCandidatePreedit(JNIEnv *env, jclass,
                                                                                              jlong handle) {
    return utf8_to_jstring(env, msime_candidate_preedit(session_of(handle)));
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_JapaneseNative_nativeCaret(JNIEnv *, jclass, jlong handle) {
    MsimeSession *session = session_of(handle);
    const int caret = msime_caret(session);
    const std::string_view preedit = msime_preedit(session);
    return static_cast<jint>(msime::utf8_to_utf16(preedit.substr(0, static_cast<size_t>(caret))).size());
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_JapaneseNative_nativeCandidateCaret(JNIEnv *, jclass,
                                                                                         jlong handle) {
    MsimeSession *session = session_of(handle);
    const int caret = msime_candidate_caret(session);
    const std::string_view preedit = msime_candidate_preedit(session);
    return static_cast<jint>(msime::utf8_to_utf16(preedit.substr(0, static_cast<size_t>(caret))).size());
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_JapaneseNative_nativeMoveCaret(JNIEnv *, jclass, jlong handle,
                                                                                        jint delta) {
    return msime_move_caret(session_of(handle), delta) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_JapaneseNative_nativeDeleteForward(JNIEnv *env, jclass,
                                                                                           jlong handle) {
    MsimeSession *session = session_of(handle);
    if (!msime_delete_forward(session)) return nullptr;
    return utf8_to_jstring(env, msime_key_commit(session));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_JapaneseNative_nativeCommit(JNIEnv *env, jclass, jlong handle,
                                                                                    jint form) {
    return utf8_to_jstring(env, msime_commit_japanese(session_of(handle), form));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_JapaneseNative_nativeInputKana(JNIEnv *env, jclass,
                                                                                       jlong handle, jstring kana) {
    MsimeSession *session = session_of(handle);
    const std::string key = jstring_to_utf8(env, kana);
    if (!msime_input_kana(session, key.c_str())) return nullptr;
    return utf8_to_jstring(env, msime_key_commit(session));
}

} // extern "C"
