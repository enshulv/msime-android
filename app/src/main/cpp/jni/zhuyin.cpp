#include "msime/capi/zhuyin.h"
#include "support.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_ZhuyinNative_nativeZhuyinActive(JNIEnv *, jclass,
                                                                                         jlong handle) {
    return msime_zhuyin_active(session_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_engine_ZhuyinNative_nativeZhuyinKey(JNIEnv *env, jclass,
                                                                                          jlong handle, jint kind,
                                                                                          jchar ch, jint modifiers,
                                                                                          jboolean list_open) {
    if (ch > 0x7f) return string_array(env, {"0", "0", ""});
    MsimeSession *session = session_of(handle);
    const int outcome =
        msime_zhuyin_key(session, kind, static_cast<char>(ch), static_cast<unsigned>(modifiers), list_open ? 1 : 0);
    return string_array(
        env, {std::to_string(outcome), std::to_string(msime_zhuyin_key_ordinal(session)), msime_key_commit(session)});
}

} // extern "C"
