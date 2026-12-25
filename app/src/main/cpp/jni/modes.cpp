#include "support.h"

#include "msime/capi/modes.h"

using namespace msime_jni;

namespace {

struct LunarBridge {
    JavaVM *vm = nullptr;
    jclass type = nullptr;
    jmethodID text = nullptr;
};

LunarBridge &lunar_bridge() {
    static LunarBridge bridge;
    return bridge;
}

int lunar_date(void *, int year, int month, int day, char *out, int capacity) {
    const LunarBridge &bridge = lunar_bridge();
    JNIEnv *env = nullptr;
    if (bridge.vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) return 0;
    auto value = static_cast<jstring>(env->CallStaticObjectMethod(bridge.type, bridge.text, year, month, day));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return 0;
    }
    const std::string text = jstring_to_utf8(env, value);
    env->DeleteLocalRef(value);
    if (text.empty() || text.size() >= static_cast<size_t>(capacity)) return 0;
    text.copy(out, text.size());
    out[text.size()] = '\0';
    return 1;
}

bool bind_lunar_date(JNIEnv *env) {
    LunarBridge &bridge = lunar_bridge();
    if (bridge.text) return true;
    jclass type = env->FindClass("app/msime/android/engine/LunarDate");
    if (!type || env->GetJavaVM(&bridge.vm) != JNI_OK) {
        env->ExceptionClear();
        return false;
    }
    bridge.type = static_cast<jclass>(env->NewGlobalRef(type));
    bridge.text = env->GetStaticMethodID(bridge.type, "text", "(III)Ljava/lang/String;");
    if (!bridge.text) env->ExceptionClear();
    return bridge.text != nullptr;
}

} // namespace

extern "C" {

JNIEXPORT void JNICALL Java_app_msime_android_engine_ModesNative_nativeBindLunarCalendar(JNIEnv *env, jclass,
                                                                                         jlong handle) {
    if (bind_lunar_date(env)) msime_set_lunar_calendar(session_of(handle), lunar_date, nullptr);
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_ModesNative_nativeEnter(JNIEnv *env, jclass, jlong handle) {
    return utf8_to_jstring(env, msime_enter(session_of(handle)));
}

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_ModesNative_nativeAvailableModes(JNIEnv *env, jclass,
                                                                                         jlong handle) {
    return utf8_to_jstring(env, msime_available_modes(session_of(handle)));
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_ModesNative_nativeEnterMode(JNIEnv *, jclass, jlong handle,
                                                                                     jchar letter) {
    if (letter > 0x7f) return JNI_FALSE;
    return msime_enter_mode(session_of(handle), static_cast<char>(letter)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_ModesNative_nativeActiveMode(JNIEnv *, jclass, jlong handle) {
    return msime_active_mode(session_of(handle));
}

} // extern "C"
