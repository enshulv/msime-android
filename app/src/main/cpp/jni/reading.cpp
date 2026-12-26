#include "msime/capi/modes.h"
#include "support.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeReadingSyllables(JNIEnv *env, jobject,
                                                                                              jlong handle) {
    MsimeSession *session = session_of(handle);
    int count = msime_reading_count(session);
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(count, string_class, nullptr);
    for (int i = 0; i < count; ++i) {
        jstring value = utf8_to_jstring(env, msime_reading_syllable(session, i));
        env->SetObjectArrayElement(array, i, value);
        env->DeleteLocalRef(value);
    }
    return array;
}

JNIEXPORT jbooleanArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeReadingFlags(JNIEnv *env, jobject,
                                                                                           jlong handle) {
    MsimeSession *session = session_of(handle);
    int count = msime_reading_count(session);
    const bool quick_mode = msime_reading_taken_by_mode(session) && msime_active_mode(session) != 0;
    std::vector<jboolean> flags{static_cast<jboolean>(msime_reading_has_helpcode(session)),
                                static_cast<jboolean>(quick_mode)};
    for (int i = 0; i < count; ++i) flags.push_back(static_cast<jboolean>(msime_reading_syllable_complete(session, i)));
    jbooleanArray array = env->NewBooleanArray(static_cast<jsize>(flags.size()));
    env->SetBooleanArrayRegion(array, 0, static_cast<jsize>(flags.size()), flags.data());
    return array;
}

} // extern "C"
