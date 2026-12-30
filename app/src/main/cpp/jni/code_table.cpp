/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
#include "msime/capi/code_table.h"
#include "support.h"

using namespace msime_jni;

extern "C" {

JNIEXPORT jstring JNICALL Java_app_msime_android_engine_CodeTableNative_importTable(JNIEnv *env, jclass, jstring source,
                                                                                    jstring target) {
    const std::string from = jstring_to_utf8(env, source);
    const std::string to = jstring_to_utf8(env, target);
    return utf8_to_jstring(env, msime_import_code_table(from.c_str(), to.c_str()));
}

} // extern "C"
