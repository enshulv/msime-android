#include "msime/capi/user_import.h"
#include "support.h"

using namespace msime_jni;

namespace {

MsimeUserImport *import_of(jlong handle) {
    return reinterpret_cast<MsimeUserImport *>(handle);
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_app_msime_android_engine_UserImportNative_open(JNIEnv *env, jclass,
                                                                            jstring pinyin_dictionary,
                                                                            jstring user_data_directory) {
    std::string dictionary = jstring_to_utf8(env, pinyin_dictionary);
    std::string directory = jstring_to_utf8(env, user_data_directory);
    return reinterpret_cast<jlong>(msime_user_import_open(dictionary.c_str(), directory.c_str()));
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_UserImportNative_stage(JNIEnv *env, jclass, jlong handle,
                                                                            jstring path) {
    std::string value = jstring_to_utf8(env, path);
    return msime_user_import_stage(import_of(handle), value.c_str());
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_UserImportNative_commit(JNIEnv *env, jclass, jlong handle,
                                                                             jstring path) {
    std::string value = jstring_to_utf8(env, path);
    return msime_user_import_commit(import_of(handle), value.c_str());
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_UserImportNative_persist(JNIEnv *, jclass, jlong handle) {
    return msime_user_import_persist(import_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_UserImportNative_close(JNIEnv *, jclass, jlong handle) {
    msime_user_import_close(import_of(handle));
}

} // extern "C"
