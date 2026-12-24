#pragma once

#include <jni.h>

#include <string>
#include <vector>

#include "msime/capi.h"
#include "msime/utf8.h"

namespace msime_jni {

inline std::string jstring_to_utf8(JNIEnv *env, jstring value) {
    if (!value) return {};
    const jchar *units = env->GetStringChars(value, nullptr);
    if (!units) return {};
    const std::u16string_view view(reinterpret_cast<const char16_t *>(units), env->GetStringLength(value));
    std::string result = msime::utf16_to_utf8(view);
    env->ReleaseStringChars(value, units);
    return result;
}

inline jstring utf8_to_jstring(JNIEnv *env, const char *value) {
    const std::u16string units = msime::utf8_to_utf16(value ? value : "");
    return env->NewString(reinterpret_cast<const jchar *>(units.data()), static_cast<jsize>(units.size()));
}

inline MsimeSession *session_of(jlong handle) {
    return reinterpret_cast<MsimeSession *>(handle);
}

inline jobjectArray string_array(JNIEnv *env, const std::vector<std::string> &values) {
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(static_cast<jsize>(values.size()), string_class, nullptr);
    for (size_t i = 0; i < values.size(); ++i) {
        jstring value = utf8_to_jstring(env, values[i].c_str());
        env->SetObjectArrayElement(array, static_cast<jsize>(i), value);
        env->DeleteLocalRef(value);
    }
    return array;
}

} // namespace msime_jni
