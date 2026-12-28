#include "msime/capi/leave.h"
#include "support.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_engine_LeaveNative_leave(JNIEnv *env, jclass, jlong handle,
                                                                               jint departure, jint highlight) {
    int drops_shown = 0;
    int passes_key = 0;
    const char *spelled = "";
    const char *text = msime_leave(session_of(handle), departure, highlight, &drops_shown, &passes_key, &spelled);
    const char *fields[] = {text, drops_shown ? "1" : "", passes_key ? "1" : "", spelled};
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(4, string_class, nullptr);
    for (int i = 0; i < 4; ++i) {
        jstring value = utf8_to_jstring(env, fields[i]);
        env->SetObjectArrayElement(array, i, value);
        env->DeleteLocalRef(value);
    }
    return array;
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_LeaveNative_picked(JNIEnv *env, jclass, jlong handle) {
    return utf8_to_jstring(env, msime_picked_text(session_of(handle)));
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_LeaveNative_discard(JNIEnv *, jclass, jlong handle) {
    msime_clear(session_of(handle));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_LeaveNative_typedCapitals(JNIEnv *, jclass, jlong handle) {
    return msime_typed_capitals(session_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
