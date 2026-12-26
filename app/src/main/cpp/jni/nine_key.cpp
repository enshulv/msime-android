#include "support.h"

#include "msime/capi/nine_key.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_engine_NineKeyNative_choices(JNIEnv *env, jclass, jlong handle) {
    MsimeSession *session = session_of(handle);
    std::vector<std::string> choices;
    const int count = msime_grid_choice_count(session);
    for (int i = 0; i < count; ++i) choices.emplace_back(msime_grid_choice_text(session, i));
    return string_array(env, choices);
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_NineKeyNative_choose(JNIEnv *env, jclass, jlong handle,
                                                                             jint index) {
    return utf8_to_jstring(env, msime_grid_choose(session_of(handle), index));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_NineKeyNative_spelled(JNIEnv *env, jclass, jlong handle) {
    return utf8_to_jstring(env, msime_grid_spelled(session_of(handle)));
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_NineKeyNative_caret(JNIEnv *, jclass, jlong handle) {
    return msime_grid_caret(session_of(handle));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_NineKeyNative_moveCaret(JNIEnv *, jclass, jlong handle,
                                                                                 jint position) {
    return msime_grid_move_caret(session_of(handle), position) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_NineKeyNative_deleteNext(JNIEnv *, jclass, jlong handle) {
    return msime_grid_delete_next(session_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_NineKeyNative_singleCharacters(JNIEnv *, jclass, jlong handle,
                                                                                        jboolean only) {
    return msime_grid_single_characters(session_of(handle), only) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_NineKeyNative_commitAll(JNIEnv *env, jclass, jlong handle) {
    return utf8_to_jstring(env, msime_grid_commit_all(session_of(handle)));
}

} // extern "C"
