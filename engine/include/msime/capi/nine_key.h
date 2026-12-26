#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

int msime_grid_choice_count(MsimeSession *session);
const char *msime_grid_choice_text(MsimeSession *session, int index);
const char *msime_grid_choose(MsimeSession *session, int index);
int msime_grid_single_characters(MsimeSession *session, int only);
int msime_grid_load_strokes(MsimeSession *session, const char *path);
int msime_grid_strokes_available(MsimeSession *session);
int msime_grid_filter_strokes(MsimeSession *session, const char *strokes);
const char *msime_grid_spelled(MsimeSession *session);
int msime_grid_caret(MsimeSession *session);
int msime_grid_move_caret(MsimeSession *session, int position);
int msime_grid_delete_next(MsimeSession *session);
const char *msime_grid_commit_all(MsimeSession *session);

#ifdef __cplusplus
}
#endif
