#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

// Adds a word under the loaded wubi version, first among the words of its code. Returns 1 on success.
int msime_wubi_add_word(MsimeSession *session, const char *code, const char *text);

#ifdef __cplusplus
}
#endif
