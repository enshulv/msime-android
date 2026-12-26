#include "msime/capi/output.h"
#include "support.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jlong JNICALL Java_app_msime_android_engine_OutputNative_nativeLoadConverter(JNIEnv *env, jclass,
                                                                                       jstring directory) {
    std::string path = jstring_to_utf8(env, directory);
    return reinterpret_cast<jlong>(msime_load_converter(path.c_str()));
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_OutputNative_nativeUseConverter(JNIEnv *, jclass, jlong handle,
                                                                                     jlong converter) {
    msime_use_converter(session_of(handle), reinterpret_cast<MsimeConverter *>(converter));
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_OutputNative_nativeSetRegion(JNIEnv *env, jclass, jlong handle,
                                                                                  jstring country) {
    std::string value = jstring_to_utf8(env, country);
    msime_set_region(session_of(handle), value.c_str());
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_OutputNative_nativeConvertText(JNIEnv *env, jclass,
                                                                                       jlong handle, jstring text) {
    std::string value = jstring_to_utf8(env, text);
    return utf8_to_jstring(env, msime_convert_text(session_of(handle), value.c_str()));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_OutputNative_nativeKeyedText(JNIEnv *env, jclass, jlong handle,
                                                                                     jstring text) {
    std::string value = jstring_to_utf8(env, text);
    return utf8_to_jstring(env, msime_keyed_text(session_of(handle), value.c_str()));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_OutputNative_nativeSimplifiedText(JNIEnv *env, jclass,
                                                                                          jlong handle, jstring text) {
    std::string value = jstring_to_utf8(env, text);
    return utf8_to_jstring(env, msime_simplified_text(session_of(handle), value.c_str()));
}

} // extern "C"
