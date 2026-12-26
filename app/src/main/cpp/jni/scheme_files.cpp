#include "msime/capi/scheme_files.h"
#include "support.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_SchemeFileNative_checkLayout(JNIEnv *env, jclass, jstring id,
                                                                                     jstring text) {
    std::string i = jstring_to_utf8(env, id);
    std::string t = jstring_to_utf8(env, text);
    return utf8_to_jstring(env, msime_check_shuangpin_layout(i.c_str(), t.c_str()));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_SchemeFileNative_builtinLayout(JNIEnv *env, jclass,
                                                                                       jint scheme) {
    return utf8_to_jstring(env, msime_builtin_shuangpin_layout(scheme));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_SchemeFileNative_encodeReadings(JNIEnv *env, jclass, jstring id,
                                                                                        jstring text,
                                                                                        jstring readings) {
    std::string i = jstring_to_utf8(env, id);
    std::string t = jstring_to_utf8(env, text);
    std::string r = jstring_to_utf8(env, readings);
    return utf8_to_jstring(env, msime_encode_shuangpin_readings(i.c_str(), t.c_str(), r.c_str()));
}

} // extern "C"
