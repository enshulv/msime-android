#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

int msime_zhuyin_active(MsimeSession *session);

// Hardware key for zhuyin. kind: KeyKind; modifiers: 1 shift, 2 ctrl, 4 alt, 8 caps lock. Returns a KeyOutcome.
// Committed text is read with msime_key_commit, the position chosen on the page with msime_zhuyin_key_ordinal.
int msime_zhuyin_key(MsimeSession *session, int kind, char ch, unsigned modifiers, int list_open);
int msime_zhuyin_key_ordinal(MsimeSession *session);

#ifdef __cplusplus
}
#endif
