#include "support.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativePunctuation(JNIEnv *env, jobject, jlong handle,
                                                                                    jchar ch) {
    return utf8_to_jstring(env, msime_punctuation(session_of(handle), static_cast<char>(ch)));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeClosingPair(JNIEnv *env, jobject, jlong handle,
                                                                                    jchar ch) {
    return utf8_to_jstring(env, msime_closing_pair(session_of(handle), static_cast<char>(ch)));
}

} // extern "C"
