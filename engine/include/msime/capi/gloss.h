#pragma once

#ifdef __cplusplus
extern "C" {
#endif

typedef struct MsimeGloss MsimeGloss;

MsimeGloss *msime_gloss_open(const char *path);
void msime_gloss_close(MsimeGloss *table);
const char *msime_gloss_lookup(MsimeGloss *table, const char *word, int limit);
const char *msime_gloss_phrase(MsimeGloss *table, const char *phrase);

#ifdef __cplusplus
}
#endif
