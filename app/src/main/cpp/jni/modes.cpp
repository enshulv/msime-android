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

struct GlyphBridge {
    JavaVM *vm = nullptr;
    jclass type = nullptr;
    jmethodID displayable = nullptr;
};

GlyphBridge &glyph_bridge() {
    static GlyphBridge bridge;
    return bridge;
}

int glyph_displayable(void *, const char *text) {
    const GlyphBridge &bridge = glyph_bridge();
    JNIEnv *env = nullptr;
    if (bridge.vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) return 1;
    jstring value = utf8_to_jstring(env, text);
    const jboolean shown = env->CallStaticBooleanMethod(bridge.type, bridge.displayable, value);
    env->DeleteLocalRef(value);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return 1;
    }
    return shown ? 1 : 0;
}

bool bind_glyph_filter(JNIEnv *env) {
    GlyphBridge &bridge = glyph_bridge();
    if (bridge.displayable) return true;
    jclass type = env->FindClass("app/msime/android/data/GlyphFilter");
    if (!type || env->GetJavaVM(&bridge.vm) != JNI_OK) {
        env->ExceptionClear();
        return false;
    }
    bridge.type = static_cast<jclass>(env->NewGlobalRef(type));
    bridge.displayable = env->GetStaticMethodID(bridge.type, "displayable", "(Ljava/lang/String;)Z");
    if (!bridge.displayable) env->ExceptionClear();
    return bridge.displayable != nullptr;
}

} // namespace

extern "C" {

JNIEXPORT void JNICALL Java_app_msime_android_engine_ModesNative_nativeBindLunarCalendar(JNIEnv *env, jclass,
                                                                                         jlong handle) {
    if (bind_lunar_date(env)) msime_set_lunar_calendar(session_of(handle), lunar_date, nullptr);
}

JNIEXPORT void JNICALL Java_app_msime_android_engine_ModesNative_nativeBindGlyphFilter(JNIEnv *env, jclass,
                                                                                       jlong handle) {
    if (bind_glyph_filter(env)) msime_set_glyph_probe(session_of(handle), glyph_displayable, nullptr);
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

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_ModesNative_nativeListingOpen(JNIEnv *, jclass, jlong handle) {
    return msime_listing_open(session_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_ModesNative_nativeCloseListing(JNIEnv *, jclass,
                                                                                        jlong handle) {
    return msime_close_listing(session_of(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL Java_app_msime_android_engine_ModesNative_nativeActiveMode(JNIEnv *, jclass, jlong handle) {
    return msime_active_mode(session_of(handle));
}

} // extern "C"
