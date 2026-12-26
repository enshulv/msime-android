#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct MsimeConverter MsimeConverter;

MsimeConverter *msime_load_converter(const char *directory);
void msime_use_converter(MsimeSession *session, MsimeConverter *converter);
void msime_set_region(MsimeSession *session, const char *country);
const char *msime_convert_text(MsimeSession *session, const char *text);
const char *msime_keyed_text(MsimeSession *session, const char *text);
const char *msime_simplified_text(MsimeSession *session, const char *text);

#ifdef __cplusplus
}
#endif
