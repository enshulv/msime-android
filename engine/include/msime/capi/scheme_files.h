#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

// Both calls need no session. The result stays valid until the next call on the same thread.
// Check: the display name on the first line, then one line per error; a layout without errors has only the name.
const char *msime_check_shuangpin_layout(const char *id, const char *text);
const char *msime_builtin_shuangpin_layout(int scheme_index);

#ifdef __cplusplus
}
#endif
