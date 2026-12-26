#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

int msime_candidate_marked(MsimeSession *session, int index);

#ifdef __cplusplus
}
#endif
