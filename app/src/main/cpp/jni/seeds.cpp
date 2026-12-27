#include "support.h"

#include "msime/capi/seeds.h"

using namespace msime_jni;

namespace {

MsimeSeedImport *job_of(jlong job) {
    return reinterpret_cast<MsimeSeedImport *>(job);
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_SeedNative_nativeSources(JNIEnv *env, jclass, jlong handle) {
    return utf8_to_jstring(env, msime_seed_sources(session_of(handle)));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_SeedNative_nativeList(JNIEnv *env, jclass, jlong handle) {
    return utf8_to_jstring(env, msime_seed_list(session_of(handle)));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_SeedNative_nativeBrowse(JNIEnv *env, jclass, jlong handle,
                                                                                jstring source, jint offset,
                                                                                jint limit) {
    const std::string id = jstring_to_utf8(env, source);
    return utf8_to_jstring(env, msime_seed_browse(session_of(handle), id.c_str(), offset, limit));
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_SeedNative_nativeReleaseSwitchedOff(JNIEnv *, jclass,
                                                                                         jlong handle) {
    msime_seed_release_switched_off(session_of(handle));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SeedNative_nativeSwitch(JNIEnv *env, jclass, jlong handle,
                                                                                 jstring source, jboolean on) {
    const std::string id = jstring_to_utf8(env, source);
    return msime_seed_switch(session_of(handle), id.c_str(), on ? 1 : 0) == 1;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SeedNative_nativeRename(JNIEnv *env, jclass, jlong handle,
                                                                                 jstring source, jstring name) {
    const std::string id = jstring_to_utf8(env, source);
    const std::string chosen = jstring_to_utf8(env, name);
    return msime_seed_rename(session_of(handle), id.c_str(), chosen.c_str()) == 1;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SeedNative_nativeDelete(JNIEnv *env, jclass, jlong handle,
                                                                                 jstring source) {
    const std::string id = jstring_to_utf8(env, source);
    return msime_seed_delete(session_of(handle), id.c_str()) == 1;
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_SeedNative_nativeSave(JNIEnv *env, jclass, jlong handle,
                                                                              jstring source, jstring oldKey,
                                                                              jstring oldText, jstring word,
                                                                              jstring typed, jlong weight) {
    const std::string id = jstring_to_utf8(env, source);
    const std::string old_key = jstring_to_utf8(env, oldKey);
    const std::string old_text = jstring_to_utf8(env, oldText);
    const std::string entry = jstring_to_utf8(env, word);
    const std::string reading = jstring_to_utf8(env, typed);
    return utf8_to_jstring(env, msime_seed_save(session_of(handle), id.c_str(), old_key.c_str(), old_text.c_str(),
                                                entry.c_str(), reading.c_str(), weight));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SeedNative_nativePackDue(JNIEnv *env, jclass, jlong handle,
                                                                                  jstring format) {
    const std::string wanted = jstring_to_utf8(env, format);
    return msime_seed_pack_due(session_of(handle), wanted.c_str()) == 1;
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_SeedNative_nativeForgetPack(JNIEnv *env, jclass, jlong handle,
                                                                                 jstring pack) {
    const std::string name = jstring_to_utf8(env, pack);
    return msime_seed_forget_pack(session_of(handle), name.c_str());
}

JNIEXPORT jlong JNICALL Java_app_msime_android_engine_SeedNative_nativeImportBegin(JNIEnv *, jclass, jlong handle) {
    return reinterpret_cast<jlong>(msime_seed_import_begin(session_of(handle)));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_SeedNative_nativeImportText(JNIEnv *env, jclass, jlong job,
                                                                                    jstring content) {
    const std::string text = jstring_to_utf8(env, content);
    return utf8_to_jstring(env, msime_seed_import_text(job_of(job), text.c_str()));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_SeedNative_nativeImportPack(JNIEnv *env, jclass, jlong job,
                                                                                    jstring path) {
    const std::string file = jstring_to_utf8(env, path);
    return utf8_to_jstring(env, msime_seed_import_pack(job_of(job), file.c_str()));
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_SeedNative_nativeImportProgress(JNIEnv *, jclass, jlong job) {
    return msime_seed_import_progress(job_of(job));
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_SeedNative_nativeImportCancel(JNIEnv *, jclass, jlong job) {
    msime_seed_import_cancel(job_of(job));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SeedNative_nativeImportCommit(JNIEnv *env, jclass, jlong job,
                                                                                       jstring name, jstring format) {
    const std::string chosen = jstring_to_utf8(env, name);
    const std::string kind = jstring_to_utf8(env, format);
    return msime_seed_import_commit(job_of(job), chosen.c_str(), kind.c_str()) == 1;
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_SeedNative_nativeImportFree(JNIEnv *, jclass, jlong job) {
    msime_seed_import_free(job_of(job));
}

} // extern "C"
