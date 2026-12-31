#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

// scheme: 0 quanpin, 1 shuangpin. An empty path drops that table. Returns 1 when the table loaded.
int msime_set_helpcode_for(MsimeSession *session, int scheme, const char *helpcode_path);

// Registers a custom layout under `id` ("custom/<file name>"). Returns the number of errors; a layout with errors is
// not selectable.
int msime_load_shuangpin_layout(MsimeSession *session, const char *id, const char *text);
const char *msime_shuangpin_layout_error(MsimeSession *session, int index);
const char *msime_shuangpin_layout_template(MsimeSession *session, int scheme_index);

const char *msime_preedit_full(MsimeSession *session);
const char *msime_preedit_split(MsimeSession *session);

// Returns 1 when the session types shuangpin with a layout where `;` is a final.
int msime_shuangpin_takes_semicolon(MsimeSession *session);

// A letter typed after turning a candidate page with the key group 0 `-=`, 1 `,.`, 2 `[]`, 3 Tab or 4 PageUp/PageDown.
// Returns 1 when it was taken as a helpcode; on 0 nothing changed and the letter is ordinary input.
int msime_input_paged_helpcode(MsimeSession *session, char letter, int group);

#ifdef __cplusplus
}
#endif
