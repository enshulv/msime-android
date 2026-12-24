#include "msime/capi.h"

#include "msime/learning/quick_phrases.h"
#include "msime/learning/user_dictionary.h"
#include "msime/resources/dictionary.h"
#include "msime/resources/helpcode.h"
#include "msime/resources/local_tables.h"
#include "msime/session.h"

#include <cstring>
#include <mutex>
#include <set>
#include <string>
#include <vector>

using namespace msime;

struct MsimeSession {
    Dictionary pinyin;
    Dictionary english;
    Dictionary wubi;
    Dictionary zhuyin;
    HelpcodeTable helpcode;
    UserDictionary user;
    QuickPhrases phrases;
    Session session;
    std::string buffer;
    std::vector<LocalCandidate> local_results;
    std::string key_commit;
    CompositionReading reading;

    MsimeSession() {
        session.set_dictionary(&pinyin);
        session.set_english_dictionary(&english);
        session.set_wubi_dictionary(&wubi);
        session.set_zhuyin_dictionary(&zhuyin);
        session.set_helpcode_table(&helpcode);
        session.set_user_dictionary(&user);
        session.set_quick_phrases(&phrases);
    }
};

extern "C" {

MsimeSession *msime_create(void) {
    return new MsimeSession();
}

void msime_destroy(MsimeSession *session) {
    delete session;
}

int msime_init(MsimeSession *session, const char *pinyin_dict_path, const char *english_dict_path,
               const char *user_dict_path) {
    if (!session) return 0;
    bool ok = session->pinyin.load(pinyin_dict_path ? pinyin_dict_path : "");
    if (pinyin_dict_path && *pinyin_dict_path) {
        std::string dir(pinyin_dict_path);
        size_t slash = dir.find_last_of("/\\");
        if (slash != std::string::npos) dir.resize(slash);
        load_local_tables(dir);
    }
    if (english_dict_path && *english_dict_path) session->english.load(english_dict_path);
    if (user_dict_path && *user_dict_path) session->user.load(user_dict_path);
    session->session.refresh();
    return ok ? 1 : 0;
}

int msime_load_wubi_dict(MsimeSession *session, const char *wubi_dict_path) {
    if (!session || !wubi_dict_path) return 0;
    return session->wubi.load(wubi_dict_path) ? 1 : 0;
}

int msime_set_helpcode(MsimeSession *session, const char *helpcode_path) {
    if (!session) return 0;
    if (!helpcode_path || !*helpcode_path) {
        session->helpcode = HelpcodeTable();
        return 0;
    }
    bool ok = session->helpcode.load(helpcode_path);
    session->session.refresh();
    return ok ? 1 : 0;
}

int msime_load_zhuyin_dict(MsimeSession *session, const char *zhuyin_dict_path) {
    if (!session || !zhuyin_dict_path) return 0;
    return session->zhuyin.load(zhuyin_dict_path) ? 1 : 0;
}

void msime_set_scheme(MsimeSession *session, int scheme) {
    if (!session) return;
    session->session.set_scheme(input_scheme_from(scheme));
}

void msime_set_shuangpin(MsimeSession *session, int scheme_index) {
    if (!session) return;
    SessionOptions options = session->session.options();
    options.shuangpin = shuangpin_scheme_from(scheme_index);
    session->session.set_options(options);
}

void msime_set_grid(MsimeSession *session, int grid) {
    if (!session) return;
    session->session.set_grid(key_grid_from(grid));
}

void msime_set_mode(MsimeSession *session, int mode) {
    if (!session || mode < static_cast<int>(InputMode::Chinese) || mode > static_cast<int>(InputMode::Japanese)) return;
    SessionOptions options = session->session.options();
    options.mode = static_cast<InputMode>(mode);
    session->session.set_options(options);
}

void msime_set_fuzzy(MsimeSession *session, unsigned rules) {
    if (!session) return;
    session->session.set_fuzzy_rules(rules);
}

void msime_set_fixed_time(MsimeSession *session, int year, int month, int day, int hour, int minute, int second,
                          int weekday) {
    if (!session) return;
    session->session.set_fixed_time(LocalDateTime{year, month, day, hour, minute, second, weekday});
}

void msime_set_option(MsimeSession *session, int option, int value) {
    if (!session) return;
    SessionOptions options = session->session.options();
    if (const OptionSpec *spec = find_option(option)) spec->set(options, value);
    session->session.set_options(options);
}

int msime_get_option(MsimeSession *session, int option) {
    if (!session) return 0;
    const OptionSpec *spec = find_option(option);
    return spec ? spec->get(session->session.options()) : 0;
}

int msime_set_option_by_key(MsimeSession *session, const char *key, int value) {
    if (!session || !key) return 0;
    return session->session.set_option(key, value) ? 1 : 0;
}

int msime_get_option_by_key(MsimeSession *session, const char *key, int *value) {
    if (!session || !key || !value) return 0;
    const OptionSpec *spec = find_option(key);
    if (!spec) return 0;
    *value = spec->get(session->session.options());
    return 1;
}

int msime_set_option_text_by_key(MsimeSession *session, const char *key, const char *value) {
    if (!session || !key || !value) return 0;
    const TextOptionSpec *spec = find_text_option(key);
    if (!spec) return 0;
    SessionOptions options = session->session.options();
    if (!spec->set(options, value)) return 0;
    session->session.set_options(options);
    return 1;
}

const char *msime_get_option_text_by_key(MsimeSession *session, const char *key) {
    if (!session || !key) return nullptr;
    const TextOptionSpec *spec = find_text_option(key);
    return spec ? spec->get(session->session.options()).c_str() : nullptr;
}

unsigned long long msime_composition_version(MsimeSession *session) {
    return session ? session->session.composition_version() : 0;
}

int msime_submit_candidate(MsimeSession *session, unsigned long long version, const char *source, const char *text,
                           const char *annotation, int placement) {
    if (!session || !source || !text) return 0;
    if (placement < static_cast<int>(ExternalPlacement::Second) ||
        placement > static_cast<int>(ExternalPlacement::PageEnd))
        return 0;
    return session->session.submit_external(version, source, text, annotation ? annotation : "",
                                            static_cast<ExternalPlacement>(placement))
               ? 1
               : 0;
}

int msime_withdraw_candidate(MsimeSession *session, unsigned long long version, const char *source) {
    if (!session || !source) return 0;
    return session->session.withdraw_external(version, source) ? 1 : 0;
}

int msime_input_letter(MsimeSession *session, char ch) {
    if (!session) return 0;
    KeyResult result = session->session.input_letter(ch);
    session->key_commit = std::move(result.committed);
    return result.accepted ? 1 : 0;
}

int msime_input_digit(MsimeSession *session, char digit) {
    if (!session) return 0;
    KeyResult result = session->session.input_digit(digit);
    session->key_commit = std::move(result.committed);
    return result.accepted ? 1 : 0;
}

const char *msime_key_commit(MsimeSession *session) {
    return session ? session->key_commit.c_str() : "";
}

int msime_reading_count(MsimeSession *session) {
    if (!session) return 0;
    session->reading = session->session.reading();
    return static_cast<int>(session->reading.syllables.size());
}

const char *msime_reading_syllable(MsimeSession *session, int index) {
    if (!session || index < 0 || index >= static_cast<int>(session->reading.syllables.size())) return "";
    return session->reading.syllables[index].text.c_str();
}

int msime_reading_syllable_complete(MsimeSession *session, int index) {
    if (!session || index < 0 || index >= static_cast<int>(session->reading.syllables.size())) return 0;
    return session->reading.syllables[index].complete ? 1 : 0;
}

int msime_reading_has_helpcode(MsimeSession *session) {
    return session && session->reading.helpcode ? 1 : 0;
}

int msime_reading_taken_by_mode(MsimeSession *session) {
    return session && session->reading.taken_by_mode ? 1 : 0;
}

void msime_set_raw(MsimeSession *session, const char *raw) {
    if (!session || !raw) return;
    session->session.set_raw(raw);
}

int msime_backspace(MsimeSession *session) {
    if (!session) return 0;
    return session->session.backspace() ? 1 : 0;
}

void msime_clear(MsimeSession *session) {
    if (session) session->session.clear_composition();
}

const char *msime_preedit(MsimeSession *session) {
    if (!session) return "";
    session->buffer = session->session.preedit();
    return session->buffer.c_str();
}

const char *msime_raw(MsimeSession *session) {
    if (!session) return "";
    return session->session.raw().c_str();
}

int msime_composing(MsimeSession *session) {
    return session && session->session.composing() ? 1 : 0;
}

int msime_candidate_count(MsimeSession *session) {
    if (!session) return 0;
    return static_cast<int>(session->session.candidates().size());
}

const char *msime_candidate_text(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &list = session->session.candidates();
    if (index < 0 || index >= static_cast<int>(list.size())) return "";
    return list[index].text.c_str();
}

const char *msime_candidate_annotation(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &list = session->session.candidates();
    if (index < 0 || index >= static_cast<int>(list.size())) return "";
    return list[index].annotation.c_str();
}

const char *msime_candidate_source(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &list = session->session.candidates();
    if (index < 0 || index >= static_cast<int>(list.size())) return "";
    return list[index].source.c_str();
}

int msime_candidate_consumed(MsimeSession *session, int index) {
    if (!session) return 0;
    const auto &list = session->session.candidates();
    if (index < 0 || index >= static_cast<int>(list.size())) return 0;
    return list[index].consumed_raw;
}

const char *msime_select(MsimeSession *session, int index) {
    if (!session) return "";
    session->buffer = session->session.select(static_cast<size_t>(index));
    return session->buffer.c_str();
}

const char *msime_commit_raw(MsimeSession *session) {
    if (!session) return "";
    session->buffer = session->session.commit_raw();
    return session->buffer.c_str();
}

const char *msime_space(MsimeSession *session) {
    if (!session) return "";
    session->buffer = session->session.space();
    return session->buffer.c_str();
}

int msime_delete_candidate(MsimeSession *session, const char *text) {
    if (!session || !text) return 0;
    return session->session.delete_candidate(text) ? 1 : 0;
}

int msime_pin_candidate(MsimeSession *session, const char *text) {
    if (!session || !text) return 0;
    return session->session.pin_candidate(text) ? 1 : 0;
}

const char *msime_punctuation(MsimeSession *session, char ch) {
    if (!session) return "";
    session->buffer = session->session.punctuation(ch);
    return session->buffer.c_str();
}

const char *msime_closing_pair(MsimeSession *session, char ch) {
    if (!session) return "";
    session->buffer = session->session.closing_pair_for(ch);
    return session->buffer.c_str();
}

void msime_reset_punctuation(MsimeSession *session) {
    if (session) session->session.reset_punctuation();
}

void msime_save_user_dictionary(MsimeSession *session) {
    if (session) session->session.save_user_dictionary();
}

void msime_set_context(MsimeSession *session, const char *context) {
    if (session) session->session.set_context(context ? context : "");
}

void msime_add_quick_phrase(MsimeSession *session, const char *code, const char *text) {
    if (session && text) session->phrases.add(code ? code : "", text);
}

int msime_quick_phrase_count(MsimeSession *session) {
    return session ? static_cast<int>(session->phrases.phrases().size()) : 0;
}

const char *msime_quick_phrase_code(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &list = session->phrases.phrases();
    if (index < 0 || index >= static_cast<int>(list.size())) return "";
    return list[index].code.c_str();
}

const char *msime_quick_phrase_text(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &list = session->phrases.phrases();
    if (index < 0 || index >= static_cast<int>(list.size())) return "";
    return list[index].text.c_str();
}

int msime_remove_quick_phrase(MsimeSession *session, const char *text) {
    if (!session || !text) return 0;
    return session->phrases.remove(text) ? 1 : 0;
}

int msime_user_word_count(MsimeSession *session) {
    return session ? static_cast<int>(session->user.all().size()) : 0;
}

const char *msime_user_word_key(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &list = session->user.all();
    if (index < 0 || index >= static_cast<int>(list.size())) return "";
    return list[index].key.c_str();
}

const char *msime_user_word_text(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &list = session->user.all();
    if (index < 0 || index >= static_cast<int>(list.size())) return "";
    return list[index].value.c_str();
}

int msime_user_word_weight(MsimeSession *session, int index) {
    if (!session) return 0;
    const auto &list = session->user.all();
    if (index < 0 || index >= static_cast<int>(list.size())) return 0;
    return list[index].weight;
}

int msime_user_add_word(MsimeSession *session, const char *key, const char *text) {
    if (!session || !text) return 0;
    return session->session.add_user_word(key ? key : "", text) ? 1 : 0;
}

int msime_user_remove_word(MsimeSession *session, const char *text) {
    if (!session || !text) return 0;
    bool removed = session->user.remove_by_value(text);
    if (removed) session->user.save();
    return removed ? 1 : 0;
}

int msime_query_emoji(MsimeSession *session, const char *keyword, int limit) {
    if (!session) return 0;
    session->local_results = query_emoji(keyword ? keyword : "", static_cast<size_t>(limit));
    return static_cast<int>(session->local_results.size());
}

int msime_query_kaomoji(MsimeSession *session, const char *keyword, int limit) {
    if (!session) return 0;
    session->local_results = query_kaomoji(keyword ? keyword : "", static_cast<size_t>(limit));
    return static_cast<int>(session->local_results.size());
}

int msime_query_symbols(MsimeSession *session, const char *keyword, int limit) {
    if (!session) return 0;
    session->local_results = query_symbols(keyword ? keyword : "", static_cast<size_t>(limit));
    return static_cast<int>(session->local_results.size());
}

int msime_local_result_count(MsimeSession *session) {
    return session ? static_cast<int>(session->local_results.size()) : 0;
}

const char *msime_local_result_text(MsimeSession *session, int index) {
    if (!session) return "";
    if (index < 0 || index >= static_cast<int>(session->local_results.size())) return "";
    return session->local_results[index].text.c_str();
}

const char *msime_local_result_annotation(MsimeSession *session, int index) {
    if (!session) return "";
    if (index < 0 || index >= static_cast<int>(session->local_results.size())) return "";
    return session->local_results[index].annotation.c_str();
}

int msime_emoji_category_count(void) {
    return emoji_category_count();
}

const char *msime_emoji_category_name(int index) {
    static std::mutex mutex;
    static std::set<std::string> names;
    const std::lock_guard<std::mutex> lock(mutex);
    return names.insert(emoji_category_name(index)).first->c_str();
}

int msime_query_emoji_category(MsimeSession *session, int category, int limit) {
    if (!session) return 0;
    session->local_results.clear();
    for (const auto &emoji : emoji_category_items(category, static_cast<size_t>(limit))) {
        session->local_results.push_back(LocalCandidate{emoji, ""});
    }
    return static_cast<int>(session->local_results.size());
}

int msime_symbol_group_count(void) {
    return static_cast<int>(symbol_groups().size());
}

const char *msime_symbol_group_name(int group) {
    const auto &groups = symbol_groups();
    if (group < 0 || group >= static_cast<int>(groups.size())) return "";
    return groups[group].name.c_str();
}

int msime_symbol_group_size(int group) {
    const auto &groups = symbol_groups();
    if (group < 0 || group >= static_cast<int>(groups.size())) return 0;
    return static_cast<int>(groups[group].symbols.size());
}

const char *msime_symbol_group_item(int group, int index) {
    const auto &groups = symbol_groups();
    if (group < 0 || group >= static_cast<int>(groups.size())) return "";
    if (index < 0 || index >= static_cast<int>(groups[group].symbols.size())) return "";
    return groups[group].symbols[index].c_str();
}

} // extern "C"
