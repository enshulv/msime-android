#include "msime/capi/peel.h"
#include "support.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jint JNICALL Java_app_msime_android_engine_PeelNative_begin(JNIEnv *, jclass, jlong handle) {
    return msime_peel_begin(session_of(handle));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_PeelNative_peel(JNIEnv *, jclass, jlong handle, jint keys) {
    return msime_peel(session_of(handle), keys) != 0;
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_PeelNative_end(JNIEnv *, jclass, jlong handle) {
    msime_peel_end(session_of(handle));
}

} // extern "C"
