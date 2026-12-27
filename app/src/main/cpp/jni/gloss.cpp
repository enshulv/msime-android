#include "msime/capi/gloss.h"
#include "support.h"

using namespace msime_jni;

namespace {

MsimeGloss *gloss_of(jlong handle) {
    return reinterpret_cast<MsimeGloss *>(handle);
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_app_msime_android_engine_GlossNative_nativeOpen(JNIEnv *env, jclass, jstring path) {
    return reinterpret_cast<jlong>(msime_gloss_open(jstring_to_utf8(env, path).c_str()));
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_GlossNative_nativeClose(JNIEnv *, jclass, jlong table) {
    msime_gloss_close(gloss_of(table));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_GlossNative_nativeLookup(JNIEnv *env, jclass, jlong table,
                                                                                 jstring word, jint limit) {
    const std::string value = jstring_to_utf8(env, word);
    return utf8_to_jstring(env, msime_gloss_lookup(gloss_of(table), value.c_str(), limit));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_GlossNative_nativePhrase(JNIEnv *env, jclass, jlong table,
                                                                                 jstring phrase) {
    const std::string value = jstring_to_utf8(env, phrase);
    return utf8_to_jstring(env, msime_gloss_phrase(gloss_of(table), value.c_str()));
}

} // extern "C"
