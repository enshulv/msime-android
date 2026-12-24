#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

int msime_punctuation_press(MsimeSession *session, char ch, const char *before, const char *after, int caps_lock,
                            unsigned long long now_ms);
int msime_punctuation_space(MsimeSession *session, const char *before, int caps_lock, unsigned long long now_ms);
const char *msime_edit_replaces(MsimeSession *session);
const char *msime_edit_insert(MsimeSession *session);
const char *msime_edit_closing(MsimeSession *session);
int msime_edit_moves_right(MsimeSession *session);
void msime_punctuation_interrupt(MsimeSession *session);
void msime_punctuation_forget_pairs(MsimeSession *session);

#ifdef __cplusplus
}
#endif
