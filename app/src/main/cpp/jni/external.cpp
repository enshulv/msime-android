#include "support.h"

using namespace msime_jni;

extern "C" {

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

} // extern "C"
