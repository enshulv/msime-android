#include "msime/capi/language_model.h"
#include "support.h"

#ifdef __ANDROID__
#include <android/log.h>
#else
#include <cstdio>
#endif

using namespace msime_jni;

namespace {

void report_guard() {
    const char *message = "sentence model search passed its time guard, keeping the rows without a model";
#ifdef __ANDROID__
    __android_log_write(ANDROID_LOG_DEBUG, "msime", message);
#else
    std::fprintf(stderr, "%s\n", message);
#endif
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_app_msime_android_engine_LanguageModelNative_nativeOpen(JNIEnv *env, jclass,
                                                                                     jstring path) {
    const std::string value = jstring_to_utf8(env, path);
    MsimeLanguageModel *model = msime_language_model_open(value.c_str());
    msime_language_model_on_guard(model, report_guard);
    return reinterpret_cast<jlong>(model);
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_LanguageModelNative_nativeFree(JNIEnv *, jclass, jlong model) {
    msime_language_model_free(reinterpret_cast<MsimeLanguageModel *>(model));
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_LanguageModelNative_nativeAttach(JNIEnv *, jclass, jlong session,
                                                                                      jlong model) {
    msime_set_language_model(session_of(session), reinterpret_cast<MsimeLanguageModel *>(model));
}

} // extern "C"
