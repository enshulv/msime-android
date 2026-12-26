#include "support.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeDeleteCandidate(JNIEnv *env, jobject,
                                                                                         jlong handle, jstring text) {
    std::string value = jstring_to_utf8(env, text);
    return msime_delete_candidate(session_of(handle), value.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativePinCandidate(JNIEnv *env, jobject,
                                                                                      jlong handle, jstring text) {
    std::string value = jstring_to_utf8(env, text);
    return msime_pin_candidate(session_of(handle), value.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeAddUserWord(JNIEnv *env, jobject, jlong handle,
                                                                                     jstring key, jstring text) {
    std::string k = jstring_to_utf8(env, key);
    std::string t = jstring_to_utf8(env, text);
    return msime_user_add_word(session_of(handle), k.c_str(), t.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeSaveUserDictionary(JNIEnv *, jobject,
                                                                                        jlong handle) {
    msime_save_user_dictionary(session_of(handle));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeImportUserDictionary(JNIEnv *env, jobject,
                                                                                              jlong handle,
                                                                                              jstring path) {
    std::string value = jstring_to_utf8(env, path);
    return msime_import_user_dictionary(session_of(handle), value.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeUserDataReadable(JNIEnv *, jobject,
                                                                                          jlong handle) {
    return msime_user_data_readable(session_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL Java_app_msime_android_core_MsimeEngine_nativeUnimportedUserLines(JNIEnv *, jobject,
                                                                                         jlong handle) {
    return msime_unimported_user_lines(session_of(handle));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeImportQuickPhrases(JNIEnv *env, jobject,
                                                                                            jlong handle,
                                                                                            jstring lines) {
    std::string value = jstring_to_utf8(env, lines);
    return msime_import_quick_phrases(session_of(handle), value.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_app_msime_android_core_MsimeEngine_nativeAddQuickPhrase(JNIEnv *env, jobject, jlong handle,
                                                                                    jstring code, jstring text) {
    std::string c = jstring_to_utf8(env, code);
    std::string t = jstring_to_utf8(env, text);
    msime_add_quick_phrase(session_of(handle), c.c_str(), t.c_str());
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeQuickPhrases(JNIEnv *env, jobject,
                                                                                          jlong handle) {
    MsimeSession *session = session_of(handle);
    int count = msime_quick_phrase_count(session);
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(count, string_class, nullptr);
    for (int i = 0; i < count; ++i) {
        std::string entry = msime_quick_phrase_code(session, i);
        entry += '\t';
        entry += msime_quick_phrase_text(session, i);
        jstring value = utf8_to_jstring(env, entry.c_str());
        env->SetObjectArrayElement(array, i, value);
        env->DeleteLocalRef(value);
    }
    return array;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeRemoveQuickPhrase(JNIEnv *env, jobject,
                                                                                           jlong handle, jstring text) {
    std::string value = jstring_to_utf8(env, text);
    return msime_remove_quick_phrase(session_of(handle), value.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeUserWords(JNIEnv *env, jobject,
                                                                                       jlong handle) {
    MsimeSession *session = session_of(handle);
    int count = msime_user_word_count(session);
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(count, string_class, nullptr);
    for (int i = 0; i < count; ++i) {
        std::string entry = msime_user_word_key(session, i);
        entry += '\t';
        entry += msime_user_word_text(session, i);
        entry += '\t';
        entry += std::to_string(msime_user_word_weight(session, i));
        jstring value = utf8_to_jstring(env, entry.c_str());
        env->SetObjectArrayElement(array, i, value);
        env->DeleteLocalRef(value);
    }
    return array;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_core_MsimeEngine_nativeRemoveUserWord(JNIEnv *env, jobject,
                                                                                        jlong handle, jstring text) {
    std::string value = jstring_to_utf8(env, text);
    return msime_user_remove_word(session_of(handle), value.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_LearningNative_nativeCandidateActions(JNIEnv *, jclass,
                                                                                           jlong handle, jint index) {
    return msime_candidate_actions(session_of(handle), index);
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_LearningNative_nativeFixedPosition(JNIEnv *, jclass, jlong handle,
                                                                                        jint index) {
    return msime_fixed_position(session_of(handle), index);
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_LearningNative_nativeFixCandidate(JNIEnv *env, jclass,
                                                                                           jlong handle, jstring text,
                                                                                           jint position) {
    std::string value = jstring_to_utf8(env, text);
    return msime_fix_candidate(session_of(handle), value.c_str(), position) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_LearningNative_nativeExportUserData(JNIEnv *env, jclass,
                                                                                             jlong handle,
                                                                                             jstring path) {
    std::string value = jstring_to_utf8(env, path);
    return msime_export_user_data(session_of(handle), value.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_LearningNative_nativeMergeUserData(JNIEnv *env, jclass,
                                                                                        jlong handle, jstring snapshot,
                                                                                        jstring seeds) {
    std::string from = jstring_to_utf8(env, snapshot);
    std::string directory = jstring_to_utf8(env, seeds);
    return msime_merge_user_data(session_of(handle), from.c_str(), directory.c_str());
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_LearningNative_nativeClearUserData(JNIEnv *, jclass,
                                                                                            jlong handle) {
    return msime_clear_user_data(session_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_LearningNative_nativeUseUserData(JNIEnv *env, jclass,
                                                                                          jlong handle,
                                                                                          jstring directory) {
    std::string value = jstring_to_utf8(env, directory);
    return msime_set_user_data(session_of(handle), value.c_str()) ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
