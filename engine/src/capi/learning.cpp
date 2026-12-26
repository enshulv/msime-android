#include "capi/handle.h"
#include "learning/selection.h"
#include "msime/learning/user_data.h"
#include "msime/output.h"

using namespace msime;

extern "C" {

int msime_delete_candidate(MsimeSession *session, const char *text) {
    if (!session || !text) return 0;
    Session &owner = session->session;
    const std::string stored = owner.state<ShownText>().stored(owner.candidates(), owner.options(), text);
    const std::string word = learning::stored_text(owner.candidates(), stored);
    if (!learning::may_delete(owner.candidates(), stored) || !learning::remove_word(session->data->words(), word))
        return 0;
    owner.requery();
    return 1;
}

int msime_pin_candidate(MsimeSession *session, const char *text) {
    if (!session || !text) return 0;
    Session &owner = session->session;
    const std::string stored = owner.state<ShownText>().stored(owner.candidates(), owner.options(), text);
    if (!*text || !learning::pin_listed(session->data->words(), owner.candidates(), stored, owner.raw())) return 0;
    owner.requery();
    return 1;
}

void msime_save_user_dictionary(MsimeSession *session) {
    if (session) session->data->words().save();
}

int msime_import_user_dictionary(MsimeSession *session, const char *legacy_path) {
    if (!session || !legacy_path) return 0;
    const bool imported = session->data->import_user_dictionary(legacy_path);
    session->session.refresh();
    return imported ? 1 : 0;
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
    return list.at(index).weight;
}

int msime_user_add_word(MsimeSession *session, const char *key, const char *text) {
    if (!session || !text) return 0;
    return *text && learning::add_word(session->data->words(), key ? key : "", text) ? 1 : 0;
}

int msime_user_remove_word(MsimeSession *session, const char *text) {
    if (!session || !text) return 0;
    UserDictionary &words = session->data->words();
    const bool removed = words.remove_by_value(text);
    if (removed) words.save();
    return removed ? 1 : 0;
}

} // extern "C"
