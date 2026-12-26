#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

const char *msime_leave(MsimeSession *session, int departure, int highlight, int *drops_shown, int *passes_key,
                        const char **spelled);

#ifdef __cplusplus
}
#endif
