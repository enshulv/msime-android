#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

void msime_set_pack_phrases(MsimeSession *session, const char *lines);

#ifdef __cplusplus
}
#endif
