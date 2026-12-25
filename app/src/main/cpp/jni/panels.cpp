#include "support.h"

using namespace msime_jni;

namespace {

jobjectArray local_results_to_array(JNIEnv *env, MsimeSession *session) {
    int count = msime_local_result_count(session);
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(count, string_class, nullptr);
    for (int i = 0; i < count; ++i) {
        std::string entry = msime_local_result_text(session, i);
        entry += '\x1f';
        entry += msime_local_result_annotation(session, i);
        jstring value = utf8_to_jstring(env, entry.c_str());
        env->SetObjectArrayElement(array, i, value);
        env->DeleteLocalRef(value);
    }
    return array;
}

} // namespace

extern "C" {

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeQueryEmoji(JNIEnv *env, jobject,
                                                                                        jlong handle, jstring keyword,
                                                                                        jint limit) {
    std::string kw = jstring_to_utf8(env, keyword);
    MsimeSession *session = session_of(handle);
    msime_query_emoji(session, kw.c_str(), limit);
    return local_results_to_array(env, session);
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeQueryKaomoji(JNIEnv *env, jobject,
                                                                                          jlong handle, jstring keyword,
                                                                                          jint limit) {
    std::string kw = jstring_to_utf8(env, keyword);
    MsimeSession *session = session_of(handle);
    msime_query_kaomoji(session, kw.c_str(), limit);
    return local_results_to_array(env, session);
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeQuerySymbols(JNIEnv *env, jobject,
                                                                                          jlong handle, jstring keyword,
                                                                                          jint limit) {
    std::string kw = jstring_to_utf8(env, keyword);
    MsimeSession *session = session_of(handle);
    msime_query_symbols(session, kw.c_str(), limit);
    return local_results_to_array(env, session);
}

JNIEXPORT jint JNICALL Java_app_msime_android_core_MsimeEngine_nativeEmojiCategoryCount(JNIEnv *, jobject) {
    return msime_emoji_category_count();
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeEmojiCategoryName(JNIEnv *env, jobject,
                                                                                          jint index) {
    return utf8_to_jstring(env, msime_emoji_category_name(index));
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeQueryEmojiCategory(JNIEnv *env, jobject,
                                                                                                jlong handle,
                                                                                                jint category,
                                                                                                jint limit) {
    MsimeSession *session = session_of(handle);
    msime_query_emoji_category(session, category, limit);
    return local_results_to_array(env, session);
}

JNIEXPORT jint JNICALL Java_app_msime_android_core_MsimeEngine_nativeSymbolGroupCount(JNIEnv *, jobject) {
    return msime_symbol_group_count();
}

JNIEXPORT jstring JNICALL Java_app_msime_android_core_MsimeEngine_nativeSymbolGroupName(JNIEnv *env, jobject,
                                                                                        jint group) {
    return utf8_to_jstring(env, msime_symbol_group_name(group));
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_core_MsimeEngine_nativeSymbolGroupItems(JNIEnv *env, jobject,
                                                                                              jint group) {
    int count = msime_symbol_group_size(group);
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(count, string_class, nullptr);
    for (int i = 0; i < count; ++i) {
        jstring value = utf8_to_jstring(env, msime_symbol_group_item(group, i));
        env->SetObjectArrayElement(array, i, value);
        env->DeleteLocalRef(value);
    }
    return array;
}

} // extern "C"
