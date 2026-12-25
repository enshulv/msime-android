#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef int (*msime_lunar_calendar)(void *user, int year, int month, int day, char *out, int capacity);
void msime_set_lunar_calendar(MsimeSession *session, msime_lunar_calendar calendar, void *user);
const char *msime_enter(MsimeSession *session);
const char *msime_available_modes(MsimeSession *session);
int msime_enter_mode(MsimeSession *session, char letter);
int msime_active_mode(MsimeSession *session);

#ifdef __cplusplus
}
#endif
