#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

const char *msime_finish(MsimeSession *session);
const char *msime_finish_at(MsimeSession *session, int highlight);
const char *msime_enter(MsimeSession *session);
int msime_load_english_phrases(MsimeSession *session, const char *path);

#ifdef __cplusplus
}
#endif
