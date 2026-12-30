#include "msime/capi.h"
#include "msime/capi/helpcode.h"

#include "capi/handle.h"
#include "capi/legacy_catalog.h"
#include "composition/composition.h"
#include "msime/lookup/autocorrect.h"
#include "msime/output.h"
#include "msime/resources/local_tables.h"

#include <algorithm>
#include <string>

using namespace msime;

extern "C" {

MsimeSession *msime_create(void) {
    return new MsimeSession();
}

void msime_destroy(MsimeSession *session) {
    delete session;
}

int msime_init(MsimeSession *session, const char *pinyin_dict_path, const char *english_dict_path,
               const char *user_data_directory) {
    if (!session) return 0;
    prepare_correction_tables();
    bool ok = session->pinyin.load(pinyin_dict_path ? pinyin_dict_path : "");
    if (pinyin_dict_path && *pinyin_dict_path) {
        std::string dir(pinyin_dict_path);
        size_t slash = dir.find_last_of("/\\");
        if (slash != std::string::npos) dir.resize(slash);
        load_local_tables(dir);
        session->dictionary_directory = dir;
    }
    if (english_dict_path && *english_dict_path) session->english.load(english_dict_path);
    if (user_data_directory && *user_data_directory) {
        session->attach(learning::UserData::open(user_data_directory,
                                                 legacy_catalog(session->pinyin, session->dictionary_directory)));
    }
    session->session.refresh();
    return ok ? 1 : 0;
}

int msime_load_wubi_dict(MsimeSession *session, const char *wubi_dict_path) {
    if (!session || !wubi_dict_path) return 0;
    bool ok = session->wubi.load(wubi_dict_path);
    session->session.refresh();
    return ok ? 1 : 0;
}

int msime_set_helpcode(MsimeSession *session, const char *helpcode_path) {
    if (!session) return 0;
    msime_set_helpcode_for(session, 1, helpcode_path);
    return msime_set_helpcode_for(session, 0, helpcode_path);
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
    SessionOptions options = session->session.options();
    options.fuzzy_rules = rules;
    session->session.set_options(options);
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

int msime_input_letter(MsimeSession *session, char ch) {
    if (!session) return 0;
    KeyResult result = session->session.input_letter(ch);
    session->key_commit = std::move(result.committed);
    return result.accepted ? 1 : 0;
}

void msime_land_next_letter(MsimeSession *session, char near, int odds) {
    if (!session) return;
    const int bounded = std::clamp(odds, 0, static_cast<int>(kAsLikelyAsTyped));
    session->session.land_next_letter(near, static_cast<uint8_t>(bounded));
}

int msime_input_letter_as_typed(MsimeSession *session, char ch) {
    if (!session) return 0;
    KeyResult result = session->session.input_letter_as_typed(ch);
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
    return static_cast<int>(session->session.state<ShownText>().listed(session->session.candidates()).size());
}

const char *msime_candidate_text(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &list = session->session.state<ShownText>().listed(session->session.candidates());
    if (index < 0 || index >= static_cast<int>(list.size())) return "";
    session->buffer = list[index].text;
    return session->buffer.c_str();
}

const char *msime_candidate_annotation(MsimeSession *session, int index) {
    if (!session) return "";
    const Candidate *word =
        session->session.state<ShownText>().word(session->session.candidates(), static_cast<size_t>(index));
    return word ? word->annotation.c_str() : "";
}

const char *msime_candidate_source(MsimeSession *session, int index) {
    if (!session) return "";
    const Candidate *word =
        session->session.state<ShownText>().word(session->session.candidates(), static_cast<size_t>(index));
    return word ? word->source.name() : "";
}

int msime_candidate_consumed(MsimeSession *session, int index) {
    if (!session) return 0;
    const Candidate *word =
        session->session.state<ShownText>().word(session->session.candidates(), static_cast<size_t>(index));
    return word ? word->consumed_raw : 0;
}

int msime_offers_single_characters(MsimeSession *session) {
    return session && session->session.offers_single_characters() ? 1 : 0;
}

int msime_show_single_characters(MsimeSession *session, int only) {
    if (!session || !session->session.composing()) return 0;
    session->session.edit([&](Composition &composition) {
        composition.show_single_characters(only != 0);
        return true;
    });
    return 1;
}

int msime_shows_single_characters(MsimeSession *session) {
    return session && session->session.composition().single_characters() ? 1 : 0;
}

int msime_append_characters(MsimeSession *session, int on) {
    if (!session || !session->session.composing()) return 0;
    session->session.append_characters(on != 0);
    return 1;
}

int msime_appends_characters(MsimeSession *session) {
    return session && session->session.composition().appends_characters() ? 1 : 0;
}

const char *msime_select(MsimeSession *session, int index) {
    if (!session) return "";
    session->buffer = session->session.select(static_cast<size_t>(index));
    return session->buffer.c_str();
}

const char *msime_select_han(MsimeSession *session, int index, int last) {
    if (!session) return "";
    const msime::HanEdge edge = last ? msime::HanEdge::Last : msime::HanEdge::First;
    session->buffer = session->session.select(static_cast<size_t>(index), edge);
    return session->buffer.c_str();
}

const char *msime_commit_raw(MsimeSession *session) {
    if (!session) return "";
    session->buffer = session->session.commit_raw();
    return session->buffer.c_str();
}

int msime_typed_capitals(MsimeSession *session) {
    if (!session) return 0;
    const auto view = session->session.composition().view();
    if (view.origin == CompositionOrigin::Grid) return 0;
    const std::string typed(view.literal());
    return std::any_of(typed.begin(), typed.end(), [](char key) { return key >= 'A' && key <= 'Z'; }) ? 1 : 0;
}

const char *msime_picked_text(MsimeSession *session) {
    if (!session) return "";
    session->buffer = session->session.picked_text();
    return session->buffer.c_str();
}

const char *msime_space(MsimeSession *session) {
    if (!session) return "";
    session->buffer = session->session.space();
    return session->buffer.c_str();
}

} // extern "C"
