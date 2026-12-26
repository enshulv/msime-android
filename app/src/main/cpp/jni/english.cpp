#include "support.h"

#include "msime/capi/english.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_EnglishNative_loadPhrases(JNIEnv *env, jclass, jlong handle,
                                                                                   jstring path) {
    const std::string value = jstring_to_utf8(env, path);
    return msime_load_english_phrases(session_of(handle), path ? value.c_str() : nullptr) == 1;
}

} // extern "C"
