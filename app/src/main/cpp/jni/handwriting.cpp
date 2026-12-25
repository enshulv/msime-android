#include "support.h"

#include <string>
#include <vector>

#include "msime/capi/handwriting.h"

using namespace msime_jni;

namespace {

MsimeHandwriting *recognizer_of(jlong handle) {
    return reinterpret_cast<MsimeHandwriting *>(handle);
}

std::vector<int> ints(JNIEnv *env, jintArray array) {
    std::vector<int> values(static_cast<size_t>(env->GetArrayLength(array)));
    env->GetIntArrayRegion(array, 0, static_cast<jsize>(values.size()), values.data());
    return values;
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_app_msime_android_engine_HandwritingNative_nativeOpen(JNIEnv *env, jclass, jstring path) {
    return reinterpret_cast<jlong>(msime_handwriting_open(jstring_to_utf8(env, path).c_str()));
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_HandwritingNative_nativeClose(JNIEnv *, jclass, jlong handle) {
    msime_handwriting_close(recognizer_of(handle));
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_engine_HandwritingNative_nativeRecognize(
    JNIEnv *env, jclass, jlong handle, jint width, jint height, jintArray stroke_sizes, jintArray points, jint limit) {
    const std::vector<int> sizes = ints(env, stroke_sizes);
    const std::vector<int> coordinates = ints(env, points);
    long long expected = 0;
    for (const int size : sizes) {
        if (size < 0) return nullptr;
        expected += 2LL * size;
    }
    if (expected != static_cast<long long>(coordinates.size())) return nullptr;

    const int count = msime_handwriting_recognize(recognizer_of(handle), width, height, sizes.data(),
                                                  static_cast<int>(sizes.size()), coordinates.data(), limit);
    if (count < 0) return nullptr;
    std::vector<std::string> results;
    for (int i = 0; i < count; ++i) results.emplace_back(msime_handwriting_result(recognizer_of(handle), i));
    return string_array(env, results);
}

} // extern "C"
