#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

int msime_load_japanese_dict(MsimeSession *session, const char *path);
const char *msime_japanese_notice(MsimeSession *session);
const char *msime_candidate_preedit(MsimeSession *session);
int msime_caret(MsimeSession *session);
int msime_candidate_caret(MsimeSession *session);
int msime_move_caret(MsimeSession *session, int delta);
int msime_delete_forward(MsimeSession *session);
const char *msime_commit_japanese(MsimeSession *session, int form);
int msime_input_kana(MsimeSession *session, const char *kana);

#ifdef __cplusplus
}
#endif
