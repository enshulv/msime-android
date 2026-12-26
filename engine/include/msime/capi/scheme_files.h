#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

// None of these need a session. The result stays valid until the next call on the same thread.
// Check: the display name on the first line, then one line per error; a layout without errors has only the name.
const char *msime_check_shuangpin_layout(const char *id, const char *text);
const char *msime_builtin_shuangpin_layout(int scheme_index);
// One output line per input line: the keys that type that full-pinyin context, empty when it has no such keys.
const char *msime_encode_shuangpin_readings(const char *id, const char *text, const char *readings);

#ifdef __cplusplus
}
#endif
