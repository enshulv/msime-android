#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef int (*msime_lunar_calendar)(void *user, int year, int month, int day, char *out, int capacity);
void msime_set_lunar_calendar(MsimeSession *session, msime_lunar_calendar calendar, void *user);
typedef int (*msime_glyph_probe)(void *user, const char *text);
void msime_set_glyph_probe(MsimeSession *session, msime_glyph_probe probe, void *user);
const char *msime_available_modes(MsimeSession *session);
int msime_enter_mode(MsimeSession *session, char letter);
int msime_active_mode(MsimeSession *session);
int msime_listing_open(MsimeSession *session);
int msime_close_listing(MsimeSession *session);
int msime_panel_search(MsimeSession *session, char group, const char *code, int limit);
const char *msime_panel_search_item(MsimeSession *session, int index);
const char *msime_panel_search_name(MsimeSession *session, int index);
// Returns 1 for an item listed because it belongs with the best match, not because it matched.
int msime_panel_search_akin(MsimeSession *session, int index);

#ifdef __cplusplus
}
#endif
