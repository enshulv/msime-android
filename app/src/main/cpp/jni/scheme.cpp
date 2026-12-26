#include "msime/capi/scheme.h"
#include "support.h"

extern "C" {

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SchemeNative_typesPinyinLetters(JNIEnv *, jclass,
                                                                                         jint scheme) {
    return msime_scheme_types_pinyin_letters(scheme) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SchemeNative_shuangpinCodes(JNIEnv *, jclass, jint scheme) {
    return msime_scheme_shuangpin_codes(scheme) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SchemeNative_fullPinyin(JNIEnv *, jclass, jint scheme) {
    return msime_scheme_full_pinyin(scheme) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SchemeNative_spellsZhuyin(JNIEnv *, jclass, jint scheme) {
    return msime_scheme_spells_zhuyin(scheme) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SchemeNative_spellsPinyin(JNIEnv *, jclass, jint scheme) {
    return msime_scheme_spells_pinyin(scheme) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_app_msime_android_engine_SchemeNative_loadsCodeTable(JNIEnv *, jclass, jint scheme) {
    return msime_scheme_loads_code_table(scheme) ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
