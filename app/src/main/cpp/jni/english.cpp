#include "support.h"

#include "msime/capi/english.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_EnglishNative_finishComposition(JNIEnv *env, jclass,
                                                                                        jlong handle, jint highlight) {
    return utf8_to_jstring(env, msime_finish_at(session_of(handle), highlight));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_EnglishNative_enter(JNIEnv *env, jclass, jlong handle) {
    return utf8_to_jstring(env, msime_enter(session_of(handle)));
}

} // extern "C"
