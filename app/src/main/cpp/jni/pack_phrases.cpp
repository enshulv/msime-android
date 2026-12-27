#include "msime/capi/pack_phrases.h"
#include "support.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT void JNICALL Java_app_msime_android_engine_PackPhrasesNative_nativeSetPackPhrases(JNIEnv *env, jclass,
                                                                                            jlong handle,
                                                                                            jstring lines) {
    msime_set_pack_phrases(session_of(handle), jstring_to_utf8(env, lines).c_str());
}

} // extern "C"
