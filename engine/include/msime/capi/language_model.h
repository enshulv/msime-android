#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct MsimeLanguageModel MsimeLanguageModel;

// Opening touches no session and may run on any thread; returns NULL when the file is not a binary model.
MsimeLanguageModel *msime_language_model_open(const char *path);
void msime_language_model_free(MsimeLanguageModel *model);

void msime_language_model_on_guard(MsimeLanguageModel *model, void (*report)(void));
// Takes ownership of the model. NULL goes back to decoding without one.
void msime_set_language_model(MsimeSession *session, MsimeLanguageModel *model);

#ifdef __cplusplus
}
#endif
