#include "msime/capi/helpcode.h"
#include "support.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_HelpcodeNative_setTable(JNIEnv *env, jclass, jlong handle,
                                                                                 jint scheme, jstring path) {
    std::string p = jstring_to_utf8(env, path);
    return msime_set_helpcode_for(session_of(handle), scheme, p.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL Java_app_msime_android_engine_HelpcodeNative_loadLayout(JNIEnv *env, jclass,
                                                                                       jlong handle, jstring id,
                                                                                       jstring text) {
    MsimeSession *session = session_of(handle);
    std::string i = jstring_to_utf8(env, id);
    std::string t = jstring_to_utf8(env, text);
    const int count = msime_load_shuangpin_layout(session, i.c_str(), t.c_str());
    std::vector<std::string> errors;
    for (int index = 0; index < count; ++index) errors.emplace_back(msime_shuangpin_layout_error(session, index));
    return string_array(env, errors);
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_HelpcodeNative_layoutTemplate(JNIEnv *env, jclass, jlong handle,
                                                                                      jint scheme) {
    return utf8_to_jstring(env, msime_shuangpin_layout_template(session_of(handle), scheme));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_HelpcodeNative_preeditFull(JNIEnv *env, jclass, jlong handle) {
    return utf8_to_jstring(env, msime_preedit_full(session_of(handle)));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_HelpcodeNative_inputPagedHelpcode(JNIEnv *, jclass,
                                                                                           jlong handle, jchar letter,
                                                                                           jint group) {
    if (letter > 0x7f) return JNI_FALSE;
    return msime_input_paged_helpcode(session_of(handle), static_cast<char>(letter), group) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_HelpcodeNative_takesSemicolon(JNIEnv *, jclass, jlong handle) {
    return msime_shuangpin_takes_semicolon(session_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
