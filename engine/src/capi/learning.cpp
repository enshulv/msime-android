#include "capi/handle.h"
#include "capi/legacy_catalog.h"
#include "learning/selection.h"
#include "learning/writing_memory.h"
#include "msime/learning/user_data.h"
#include "msime/output.h"
#include "pipeline/learning_ops.h"

#include <limits>

using namespace msime;

namespace {

int64_t now(const Session &session) {
    return pipeline::seconds_of(session.now());
}

learning::Shown shown_by(const Session &session) {
    const bool ranked_line = !session.composition().single_characters();
    return {session.candidates(),        session.raw(), now(session), session.reading().kana,
            session.reading().grid_slot, ranked_line};
}

std::string stored_word(Session &session, const std::string &displayed) {
    return session.state<ShownText>().stored(session.candidates(), displayed);
}

const std::vector<Listed> &listed_by(Session &session) {
    return session.state<ShownText>().listed(session.candidates());
}

std::optional<size_t> listed_at(Session &session, const std::string &displayed) {
    const auto &list = listed_by(session);
    for (size_t i = 0; i < list.size(); ++i) {
        if (list[i].text == displayed) return i;
    }
    return std::nullopt;
}

void remember_writing_at(MsimeSession *session, const std::string &displayed) {
    Session &owner = session->session;
    if (const auto at = listed_at(owner, displayed))
        owner.state<ShownText>().remember(owner.candidates(), *at, owner.options(), &session->data->words());
}

} // namespace

extern "C" {

int msime_delete_candidate(MsimeSession *session, const char *text) {
    if (!session || !text) return 0;
    Session &owner = session->session;
    const std::string stored = stored_word(owner, text);
    const auto at = listed_at(owner, text);
    const Candidate word = at ? owner.candidates()[listed_by(owner)[*at].word] : Candidate{};
    if (!learning::delete_listed(session->data->words(), shown_by(owner), stored)) return 0;
    learning::forget_writing(session->data->words(), word);
    owner.requery();
    return 1;
}

int msime_pin_candidate(MsimeSession *session, const char *text) {
    if (!session || !text) return 0;
    Session &owner = session->session;
    const std::string stored = stored_word(owner, text);
    if (!*text || !learning::pin_listed(session->data->words(), shown_by(owner), stored)) return 0;
    remember_writing_at(session, text);
    owner.requery();
    return 1;
}

int msime_fix_candidate(MsimeSession *session, const char *text, int position) {
    if (!session || !text) return 0;
    Session &owner = session->session;
    const std::string stored = stored_word(owner, text);
    if (!learning::fix_listed(session->data->words(), shown_by(owner), stored, position)) return 0;
    remember_writing_at(session, text);
    owner.requery();
    return 1;
}

int msime_candidate_actions(MsimeSession *session, int index) {
    if (!session || index < 0 || index >= static_cast<int>(listed_by(session->session).size())) return 0;
    const size_t word = listed_by(session->session)[static_cast<size_t>(index)].word;
    return learning::actions_on(session->data->words(), shown_by(session->session), word);
}

int msime_fixed_position(MsimeSession *session, int index) {
    if (!session || index < 0 || index >= static_cast<int>(listed_by(session->session).size())) return 0;
    const size_t word = listed_by(session->session)[static_cast<size_t>(index)].word;
    const auto shown = shown_by(session->session);
    return static_cast<int>(learning::fixed_position_of(session->data->words(), shown, word));
}

int msime_export_user_data(MsimeSession *session, const char *path) {
    if (!session || !path) return 0;
    return session->data->export_snapshot(path) ? 1 : 0;
}

int msime_merge_user_data(MsimeSession *session, const char *snapshot_path, const char *seeds_directory) {
    if (!session || !snapshot_path || !seeds_directory) return -1;
    const int changed = session->data->merge_snapshot(snapshot_path, seeds_directory);
    session->session.refresh();
    return changed;
}

int msime_clear_user_data(MsimeSession *session) {
    if (!session) return 0;
    const bool cleared = session->data->clear();
    session->session.refresh();
    return cleared ? 1 : 0;
}

int msime_user_data_readable(MsimeSession *session) {
    return session && session->data->readable() ? 1 : 0;
}

int msime_set_user_data(MsimeSession *session, const char *user_data_directory) {
    if (!session || !user_data_directory) return 0;
    session->attach(
        learning::UserData::open(user_data_directory, legacy_catalog(session->pinyin, session->dictionary_directory)));
    session->session.refresh();
    return 1;
}

void msime_save_user_dictionary(MsimeSession *session) {
    if (session) session->data->words().save();
}

int msime_import_user_dictionary(MsimeSession *session, const char *legacy_path) {
    if (!session || !legacy_path) return 0;
    const bool imported = session->data->import_user_dictionary(
        legacy_path, legacy_catalog(session->pinyin, session->dictionary_directory));
    session->session.refresh();
    return imported ? 1 : 0;
}

int msime_unimported_user_lines(MsimeSession *session) {
    return session ? session->data->unimported_legacy_lines() : 0;
}

int msime_import_quick_phrases(MsimeSession *session, const char *lines) {
    if (!session || !lines) return 0;
    const bool imported = session->data->import_quick_phrases(lines);
    session->session.refresh();
    return imported ? 1 : 0;
}

void msime_add_quick_phrase(MsimeSession *session, const char *code, const char *text) {
    if (session && text) session->data->phrases().add(code ? code : "", text);
}

int msime_quick_phrase_count(MsimeSession *session) {
    return session ? static_cast<int>(session->data->phrases().phrases().size()) : 0;
}

const char *msime_quick_phrase_code(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &list = session->data->phrases().phrases();
    if (index < 0 || index >= static_cast<int>(list.size())) return "";
    return list[index].code.c_str();
}

const char *msime_quick_phrase_text(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &list = session->data->phrases().phrases();
    if (index < 0 || index >= static_cast<int>(list.size())) return "";
    return list[index].text.c_str();
}

int msime_remove_quick_phrase(MsimeSession *session, const char *text) {
    if (!session || !text) return 0;
    return session->data->phrases().remove(text) ? 1 : 0;
}

int msime_user_word_count(MsimeSession *session) {
    return session ? static_cast<int>(session->data->words().size()) : 0;
}

const char *msime_user_word_key(MsimeSession *session, int index) {
    if (!session) return "";
    const UserDictionary &list = session->data->words();
    if (index < 0 || index >= static_cast<int>(list.size())) return "";
    return list.at(index).key.c_str();
}

const char *msime_user_word_text(MsimeSession *session, int index) {
    if (!session) return "";
    const UserDictionary &list = session->data->words();
    if (index < 0 || index >= static_cast<int>(list.size())) return "";
    return list.at(index).value.c_str();
}

int msime_user_word_weight(MsimeSession *session, int index) {
    if (!session) return 0;
    const UserDictionary &list = session->data->words();
    if (index < 0 || index >= static_cast<int>(list.size())) return 0;
    return static_cast<int>(
        std::min<int64_t>(list.at(index).weight / learning::kWeightUnit, std::numeric_limits<int>::max()));
}

int msime_user_add_word(MsimeSession *session, const char *key, const char *text) {
    if (!session || !text) return 0;
    return *text && learning::add_word(session->data->words(), key ? key : "", text, now(session->session)) ? 1 : 0;
}

int msime_user_remove_word(MsimeSession *session, const char *text) {
    if (!session || !text) return 0;
    return learning::remove_word(session->data->words(), text, now(session->session)) ? 1 : 0;
}

} // extern "C"
