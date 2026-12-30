#pragma once

#ifdef __cplusplus
extern "C" {
#endif

typedef struct MsimeSession MsimeSession;

MsimeSession *msime_create(void);
void msime_destroy(MsimeSession *session);

// Loads dictionaries. Returns 1 on success (pinyin dictionary loaded).
int msime_init(MsimeSession *session, const char *pinyin_dict_path, const char *english_dict_path,
               const char *user_data_directory);
// Switches to the user data in another directory.
int msime_set_user_data(MsimeSession *session, const char *user_data_directory);
int msime_fix_candidate(MsimeSession *session, const char *text, int position);
int msime_candidate_actions(MsimeSession *session, int index);
int msime_fixed_position(MsimeSession *session, int index);
int msime_export_user_data(MsimeSession *session, const char *path);
int msime_merge_user_data(MsimeSession *session, const char *snapshot_path, const char *seeds_directory);
int msime_clear_user_data(MsimeSession *session);
// Returns 0 while the stored records could not be read; they are then left untouched.
int msime_user_data_readable(MsimeSession *session);
// Imports a pre-journal word list, once per file name. Returns 1 when nothing is left to import from that path.
int msime_import_user_dictionary(MsimeSession *session, const char *legacy_path);
int msime_unimported_user_lines(MsimeSession *session);
// Imports "code\ttext" lines. Returns 1 once they are durably stored, so the caller may drop its copy.
int msime_import_quick_phrases(MsimeSession *session, const char *lines);

// Loads the optional wubi86 table. Returns 1 on success.
int msime_load_wubi_dict(MsimeSession *session, const char *wubi_dict_path);
// Loads the optional zhuyin (bopomofo) table. Returns 1 on success.
int msime_load_zhuyin_dict(MsimeSession *session, const char *zhuyin_dict_path);
// Loads a shape-code (辅助码) table for the current session. Returns 1 on success.
int msime_set_helpcode(MsimeSession *session, const char *helpcode_path);

// scheme: 0 quanpin, 1 shuangpin, 2 nine-key grid, 3 wubi86
void msime_set_scheme(MsimeSession *session, int scheme);
// shuangpin scheme index (see ShuangpinScheme, 0 = xiaohe)
void msime_set_shuangpin(MsimeSession *session, int scheme_index);
// grid: 0 nine-key, 1 fourteen-key, 2 eighteen-key
void msime_set_grid(MsimeSession *session, int grid);
// mode: 0 chinese, 1 english
void msime_set_mode(MsimeSession *session, int mode);
void msime_set_fuzzy(MsimeSession *session, unsigned rules);
void msime_set_fixed_time(MsimeSession *session, int year, int month, int day, int hour, int minute, int second,
                          int weekday);
// option ids (see engine option table in capi.cpp)
void msime_set_option(MsimeSession *session, int option, int value);
int msime_get_option(MsimeSession *session, int option);
int msime_set_option_by_key(MsimeSession *session, const char *key, int value);
int msime_get_option_by_key(MsimeSession *session, const char *key, int *value);
int msime_set_option_text_by_key(MsimeSession *session, const char *key, const char *value);
const char *msime_get_option_text_by_key(MsimeSession *session, const char *key);

unsigned long long msime_composition_version(MsimeSession *session);
int msime_submit_candidate(MsimeSession *session, unsigned long long version, const char *source, const char *text,
                           const char *annotation, int placement);
int msime_withdraw_candidate(MsimeSession *session, unsigned long long version, const char *source);

int msime_input_letter(MsimeSession *session, char ch);
int msime_input_letter_as_typed(MsimeSession *session, char ch);
void msime_land_next_letter(MsimeSession *session, char near, int odds);
int msime_input_digit(MsimeSession *session, char digit);
const char *msime_key_commit(MsimeSession *session);
int msime_reading_count(MsimeSession *session);
const char *msime_reading_syllable(MsimeSession *session, int index);
int msime_reading_syllable_complete(MsimeSession *session, int index);
int msime_reading_has_helpcode(MsimeSession *session);
int msime_reading_taken_by_mode(MsimeSession *session);
void msime_set_raw(MsimeSession *session, const char *raw);
int msime_backspace(MsimeSession *session);
void msime_clear(MsimeSession *session);

const char *msime_preedit(MsimeSession *session);
const char *msime_raw(MsimeSession *session);
int msime_composing(MsimeSession *session);

int msime_candidate_count(MsimeSession *session);
const char *msime_candidate_text(MsimeSession *session, int index);
const char *msime_candidate_annotation(MsimeSession *session, int index);
const char *msime_candidate_source(MsimeSession *session, int index);
int msime_candidate_consumed(MsimeSession *session, int index);

int msime_offers_single_characters(MsimeSession *session);
int msime_show_single_characters(MsimeSession *session, int only);
int msime_shows_single_characters(MsimeSession *session);
int msime_append_characters(MsimeSession *session, int on);
int msime_appends_characters(MsimeSession *session);

const char *msime_select(MsimeSession *session, int index);
const char *msime_select_han(MsimeSession *session, int index, int last);
const char *msime_commit_raw(MsimeSession *session);
int msime_typed_capitals(MsimeSession *session);
// Words picked from the front of the line that are still being composed; empty when there are none.
const char *msime_picked_text(MsimeSession *session);
const char *msime_space(MsimeSession *session);
const char *msime_finish(MsimeSession *session);
const char *msime_enter(MsimeSession *session);
int msime_delete_candidate(MsimeSession *session, const char *text);
int msime_pin_candidate(MsimeSession *session, const char *text);

const char *msime_punctuation(MsimeSession *session, char ch);
void msime_reset_punctuation(MsimeSession *session);
void msime_save_user_dictionary(MsimeSession *session);

// Quick phrases: each entry is "code\ttext".
void msime_add_quick_phrase(MsimeSession *session, const char *code, const char *text);
int msime_quick_phrase_count(MsimeSession *session);
const char *msime_quick_phrase_code(MsimeSession *session, int index);
const char *msime_quick_phrase_text(MsimeSession *session, int index);
int msime_remove_quick_phrase(MsimeSession *session, const char *text);

int msime_user_word_count(MsimeSession *session);
const char *msime_user_word_key(MsimeSession *session, int index);
const char *msime_user_word_text(MsimeSession *session, int index);
int msime_user_word_weight(MsimeSession *session, int index);
int msime_user_remove_word(MsimeSession *session, const char *text);
int msime_user_add_word(MsimeSession *session, const char *key, const char *text);

// Local panels.
int msime_query_emoji(MsimeSession *session, const char *keyword, int limit);
int msime_query_kaomoji(MsimeSession *session, const char *keyword, int limit);
int msime_query_symbols(MsimeSession *session, const char *keyword, int limit);
int msime_local_result_count(MsimeSession *session);
const char *msime_local_result_text(MsimeSession *session, int index);
const char *msime_local_result_annotation(MsimeSession *session, int index);
int msime_emoji_category_count(void);
const char *msime_emoji_category_name(int index);
int msime_query_emoji_category(MsimeSession *session, int category, int limit);
int msime_symbol_group_count(void);
const char *msime_symbol_group_name(int group);
int msime_symbol_group_size(int group);
const char *msime_symbol_group_item(int group, int index);

#ifdef __cplusplus
}
#endif
