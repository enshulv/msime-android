#pragma once

#ifdef __cplusplus
extern "C" {
#endif

typedef struct MsimeUserImport MsimeUserImport;

// Returns null when the pinyin dictionary does not load. The other tables are read from its directory.
MsimeUserImport *msime_user_import_open(const char *pinyin_dict_path, const char *user_data_directory);
// May run on another thread than the one typing. Returns the word list lines without a place, or -1.
int msime_user_import_stage(MsimeUserImport *import, const char *path);
// Call on the typing thread, after the last stage. Returns -1 unless the file's records are written, else the added
// words that the dictionaries already hold.
int msime_user_import_commit(MsimeUserImport *import, const char *path);
// Returns 1 once every commit so far is on disk, else 0. May run on any thread.
int msime_user_import_persist(MsimeUserImport *import);
void msime_user_import_close(MsimeUserImport *import);

#ifdef __cplusplus
}
#endif
