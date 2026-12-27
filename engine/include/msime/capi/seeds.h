#pragma once

#include "msime/capi.h"

#ifdef __cplusplus
extern "C" {
#endif

const char *msime_seed_sources(MsimeSession *session);
const char *msime_seed_list(MsimeSession *session);
const char *msime_seed_browse(MsimeSession *session, const char *source, int offset, int limit);
void msime_seed_release_switched_off(MsimeSession *session);
int msime_seed_switch(MsimeSession *session, const char *source, int on);
int msime_seed_rename(MsimeSession *session, const char *source, const char *name);
int msime_seed_delete(MsimeSession *session, const char *source);
const char *msime_seed_save(MsimeSession *session, const char *source, const char *old_key, const char *old_text,
                            const char *word, const char *typed, long long weight);

int msime_seed_pack_due(MsimeSession *session, const char *format);
int msime_seed_forget_pack(MsimeSession *session, const char *pack);
typedef struct MsimeSeedImport MsimeSeedImport;

MsimeSeedImport *msime_seed_import_begin(MsimeSession *session);
const char *msime_seed_import_text(MsimeSeedImport *job, const char *content);
const char *msime_seed_import_pack(MsimeSeedImport *job, const char *path);
int msime_seed_import_progress(const MsimeSeedImport *job);
void msime_seed_import_cancel(MsimeSeedImport *job);
int msime_seed_import_commit(MsimeSeedImport *job, const char *name, const char *format);
void msime_seed_import_free(MsimeSeedImport *job);

#ifdef __cplusplus
}
#endif
