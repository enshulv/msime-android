#include "msime/capi/punctuation.h"
#include "support.h"

using namespace msime_jni;

namespace {

jobjectArray edit_to_array(JNIEnv *env, MsimeSession *session) {
    return string_array(env, {msime_edit_replaces(session), msime_edit_insert(session), msime_edit_closing(session),
                              msime_edit_moves_right(session) ? "1" : ""});
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativePunctuation(JNIEnv *env, jobject, jlong handle,
                                                                                    jchar ch) {
    if (ch > 0x7f) return utf8_to_jstring(env, "");
    return utf8_to_jstring(env, msime_punctuation(session_of(handle), static_cast<char>(ch)));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeClosingPair(JNIEnv *env, jobject, jlong handle,
                                                                                    jchar ch) {
    if (ch > 0x7f) return utf8_to_jstring(env, "");
    return utf8_to_jstring(env, msime_closing_pair(session_of(handle), static_cast<char>(ch)));
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_engine_PunctuationNative_nativePunctuationPress(
    JNIEnv *env, jclass, jlong handle, jchar ch, jstring before, jstring after, jboolean caps_lock, jlong now_ms,
    jint highlight) {
    if (ch > 0x7f) return string_array(env, {"", "", "", ""});
    MsimeSession *session = session_of(handle);
    std::string left = jstring_to_utf8(env, before);
    std::string right = jstring_to_utf8(env, after);
    msime_punctuation_press_at(session, static_cast<char>(ch), before ? left.c_str() : nullptr,
                               after ? right.c_str() : nullptr, caps_lock, static_cast<unsigned long long>(now_ms),
                               highlight);
    return edit_to_array(env, session);
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_engine_PunctuationNative_nativePunctuationSpace(
    JNIEnv *env, jclass, jlong handle, jstring before, jboolean caps_lock, jlong now_ms) {
    MsimeSession *session = session_of(handle);
    std::string left = jstring_to_utf8(env, before);
    if (!msime_punctuation_space(session, before ? left.c_str() : nullptr, caps_lock,
                                 static_cast<unsigned long long>(now_ms)))
        return nullptr;
    return edit_to_array(env, session);
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_PunctuationNative_nativePunctuationInterrupt(JNIEnv *, jclass,
                                                                                                  jlong handle) {
    msime_punctuation_interrupt(session_of(handle));
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_PunctuationNative_nativeForgetPunctuationPairs(JNIEnv *, jclass,
                                                                                                    jlong handle) {
    msime_punctuation_forget_pairs(session_of(handle));
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_PunctuationNative_nativePunctuationDeleted(JNIEnv *env, jclass,
                                                                                                jlong handle,
                                                                                                jstring before) {
    msime_punctuation_deleted(session_of(handle), jstring_to_utf8(env, before).c_str());
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_PunctuationNative_nativeResetPunctuation(JNIEnv *, jclass,
                                                                                              jlong handle) {
    msime_reset_punctuation(session_of(handle));
}

} // extern "C"
