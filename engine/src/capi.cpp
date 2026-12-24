#include "msime/capi.h"

#include "msime/dictionary.h"
#include "msime/local_modes.h"
#include "msime/session.h"
#include "msime/shuangpin.h"
#include "msime/user_dictionary.h"

#include <cstring>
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

MsimeSession *msime_create(void) { return new MsimeSession(); }

void msime_destroy(MsimeSession *session) { delete session; }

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
    session->session.set_scheme(static_cast<InputScheme>(scheme));
}

void msime_set_shuangpin(MsimeSession *session, int scheme_index) {
    if (!session) return;
    SessionOptions options = session->session.options();
    options.shuangpin = static_cast<ShuangpinScheme>(scheme_index);
    session->session.set_options(options);
}

void msime_set_grid(MsimeSession *session, int grid) {
    if (!session) return;
    session->session.set_grid(static_cast<KeyGrid>(grid));
}

void msime_set_mode(MsimeSession *session, int mode) {
    if (!session) return;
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

// Option ids shared with the Java settings screen.
enum OptionId {
    kOptJianpin = 1,
    kOptSentence = 2,
    kOptPrefixCompletion = 3,
    kOptEnglishMix = 4,
    kOptMixedEmoji = 5,
    kOptMixedKaomoji = 6,
    kOptMixedDateTime = 7,
    kOptMixedQuickPhrase = 8,
    kOptVMode = 9,
    kOptLearning = 10,
    kOptChinesePunctuation = 11,
    kOptFullWidth = 12,
    kOptTraditional = 13,
    kOptPairedPunctuation = 14,
    kOptUppercaseLiteral = 15,
    kOptNineKeyEnglish = 16,
    kOptHelpcode = 17,
};

void msime_set_option(MsimeSession *session, int option, int value) {
    if (!session) return;
    SessionOptions options = session->session.options();
    bool flag = value != 0;
    switch (option) {
        case kOptJianpin: options.jianpin_enabled = flag; break;
        case kOptSentence: options.sentence_enabled = flag; break;
        case kOptPrefixCompletion: options.prefix_completion_enabled = flag; break;
        case kOptEnglishMix: options.english_enabled = flag; break;
        case kOptMixedEmoji: options.mixed_emoji = flag; break;
        case kOptMixedKaomoji: options.mixed_kaomoji = flag; break;
        case kOptMixedDateTime: options.mixed_date_time = flag; break;
        case kOptMixedQuickPhrase: options.mixed_quick_phrases = flag; break;
        case kOptVMode: options.v_mode_enabled = flag; break;
        case kOptLearning: options.learning_enabled = flag; break;
        case kOptChinesePunctuation: options.chinese_punctuation = flag; break;
        case kOptFullWidth: options.full_width = flag; break;
        case kOptTraditional: options.traditional = flag; break;
        case kOptPairedPunctuation: options.paired_punctuation = flag; break;
        case kOptUppercaseLiteral: options.uppercase_literal = flag; break;
        case kOptNineKeyEnglish: options.nine_key_english = flag; break;
        case kOptHelpcode: options.helpcode_enabled = flag; break;
        default: break;
    }
    session->session.set_options(options);
}

int msime_get_option(MsimeSession *session, int option) {
    if (!session) return 0;
    const SessionOptions &o = session->session.options();
    switch (option) {
        case kOptJianpin: return o.jianpin_enabled;
        case kOptSentence: return o.sentence_enabled;
        case kOptPrefixCompletion: return o.prefix_completion_enabled;
        case kOptEnglishMix: return o.english_enabled;
        case kOptMixedEmoji: return o.mixed_emoji;
        case kOptMixedKaomoji: return o.mixed_kaomoji;
        case kOptMixedDateTime: return o.mixed_date_time;
        case kOptMixedQuickPhrase: return o.mixed_quick_phrases;
        case kOptVMode: return o.v_mode_enabled;
        case kOptLearning: return o.learning_enabled;
        case kOptChinesePunctuation: return o.chinese_punctuation;
        case kOptFullWidth: return o.full_width;
        case kOptTraditional: return o.traditional;
        case kOptPairedPunctuation: return o.paired_punctuation;
        case kOptUppercaseLiteral: return o.uppercase_literal;
        case kOptNineKeyEnglish: return o.nine_key_english;
        case kOptHelpcode: return o.helpcode_enabled;
        default: return 0;
    }
}

int msime_input_letter(MsimeSession *session, char ch) {
    if (!session) return 0;
    return session->session.input_letter(ch) ? 1 : 0;
}

int msime_input_digit(MsimeSession *session, char digit) {
    if (!session) return 0;
    return session->session.input_digit(digit) ? 1 : 0;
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

int msime_composing(MsimeSession *session) { return session && session->session.composing() ? 1 : 0; }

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
    if (session) session->session.clear_composition();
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
    session->session.add_user_word(key ? key : "", text);
    return 1;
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

int msime_emoji_category_count(void) { return emoji_category_count(); }

const char *msime_emoji_category_name(int index) {
    static std::string buffer;
    buffer = emoji_category_name(index);
    return buffer.c_str();
}

int msime_query_emoji_category(MsimeSession *session, int category, int limit) {
    if (!session) return 0;
    session->local_results.clear();
    for (const auto &emoji : emoji_category_items(category, static_cast<size_t>(limit))) {
        session->local_results.push_back(LocalCandidate{emoji, ""});
    }
    return static_cast<int>(session->local_results.size());
}

int msime_symbol_group_count(void) { return static_cast<int>(symbol_groups().size()); }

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
