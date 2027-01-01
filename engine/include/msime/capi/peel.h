#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

// Keeps the composition as it stands and returns how many keys stand before the caret.
int msime_peel_begin(MsimeSession *session);

// Shows the kept composition without the last `keys` keys before the caret. 0 puts every key back exactly as it was.
// Returns 0 and changes nothing once the composition was changed by anything but this function.
int msime_peel(MsimeSession *session, int keys);

void msime_peel_end(MsimeSession *session);

#ifdef __cplusplus
}
#endif
