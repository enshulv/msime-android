#include "jni/support.h"
#include "msime/neural/neural.h"

using namespace msime_jni;

namespace {

MsimeNeuralModel *model_of(jlong handle) {
    return reinterpret_cast<MsimeNeuralModel *>(handle);
}

MsimeNeuralJob *job_of(jlong handle) {
    return reinterpret_cast<MsimeNeuralJob *>(handle);
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_app_msime_android_engine_neural_NeuralNative_nativeOpen(JNIEnv *env, jclass,
                                                                                     jstring path) {
    const std::string value = jstring_to_utf8(env, path);
    return reinterpret_cast<jlong>(msime_neural_open(value.c_str()));
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_neural_NeuralNative_nativeFree(JNIEnv *, jclass, jlong model) {
    msime_neural_free(model_of(model));
}

JNIEXPORT jlong JNICALL Java_app_msime_android_engine_neural_NeuralNative_nativePrepare(JNIEnv *, jclass, jlong session,
                                                                                        jboolean sentence,
                                                                                        jboolean words) {
    return reinterpret_cast<jlong>(msime_neural_prepare(session_of(session), sentence, words));
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_neural_NeuralNative_nativeRun(JNIEnv *env, jclass, jlong model,
                                                                                   jlong job, jstring context) {
    const std::string value = jstring_to_utf8(env, context);
    msime_neural_run(model_of(model), job_of(job), value.c_str());
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_neural_NeuralNative_nativeApply(JNIEnv *, jclass,
                                                                                         jlong session, jlong job) {
    return msime_neural_apply(session_of(session), job_of(job)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_neural_NeuralNative_nativeJobCancel(JNIEnv *, jclass, jlong job) {
    msime_neural_job_cancel(job_of(job));
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_neural_NeuralNative_nativeJobFree(JNIEnv *, jclass, jlong job) {
    msime_neural_job_free(job_of(job));
}

} // extern "C"
