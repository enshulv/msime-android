#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

const char *msime_dictionary_browse(MsimeSession *session, int kind, const char *query, int offset, int limit);
const char *msime_dictionary_save(MsimeSession *session, int kind, const char *old_key, const char *old_text,
                                  const char *word, const char *typed, long long weight);
int msime_dictionary_delete(MsimeSession *session, int kind, const char *key, const char *text);
const char *msime_dictionary_export(MsimeSession *session, int kind);
const char *msime_dictionary_import(MsimeSession *session, int kind, const char *content, int annotate);

const char *msime_phrase_browse(MsimeSession *session, const char *query, int whole_code, int offset, int limit);
int msime_phrase_save(MsimeSession *session, const char *old_code, const char *old_text, const char *code,
                      const char *text, long long weight);
int msime_phrase_save_unweighted(MsimeSession *session, const char *old_code, const char *old_text, const char *code,
                                 const char *text);
int msime_phrase_delete(MsimeSession *session, const char *code, const char *text);
const char *msime_phrase_export(MsimeSession *session);
const char *msime_phrase_import(MsimeSession *session, const char *content);

#ifdef __cplusplus
}
#endif
