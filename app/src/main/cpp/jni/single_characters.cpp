#include "support.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SingleCharacterNative_offered(JNIEnv *, jclass, jlong handle) {
    return msime_offers_single_characters(session_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SingleCharacterNative_shown(JNIEnv *, jclass, jlong handle) {
    return msime_shows_single_characters(session_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SingleCharacterNative_show(JNIEnv *, jclass, jlong handle,
                                                                                    jboolean only) {
    return msime_show_single_characters(session_of(handle), only) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SingleCharacterNative_append(JNIEnv *, jclass, jlong handle,
                                                                                      jboolean on) {
    return msime_append_characters(session_of(handle), on) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SingleCharacterNative_appends(JNIEnv *, jclass, jlong handle) {
    return msime_appends_characters(session_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
