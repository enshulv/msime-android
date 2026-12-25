#include "msime/capi/japanese.h"

#include "capi/handle.h"
#include "composition/composition.h"
#include "msime/kana.h"
#include "msime/output.h"
#include "msime/resources/japanese_dictionary.h"
#include "query/japanese_input.h"

#include <optional>

namespace {

enum class Form { Hiragana, Katakana, HalfKatakana, FullLetters };

std::optional<size_t> japanese_in(const msime::Session &session) {
    if (!session.composing()) return std::nullopt;
    return msime::japanese_prefix(session.options(), session.composition().view());
}

bool edit_japanese(msime::Session &session, bool (*change)(msime::Composition &, const msime::CompositionEdit &, int),
                   int argument) {
    if (!japanese_in(session)) return false;
    return session.edit([&](msime::Composition &composition) {
        return change(composition, msime::japanese_edit(session.options(), composition.view()), argument);
    });
}

std::string converted(const std::string &keys, Form form) {
    if (form == Form::FullLetters) return msime::to_fullwidth(keys);
    const msime::RomajiResult read = msime::romaji_to_hiragana(keys);
    std::string kana = read.kana;
    if (form == Form::Katakana) kana = msime::hiragana_to_katakana(kana);
    if (form == Form::HalfKatakana) kana = msime::hiragana_to_halfwidth_katakana(kana);
    return kana + read.pending;
}

} // namespace

extern "C" {

int msime_load_japanese_dict(MsimeSession *session, const char *path) {
    if (!session) return 0;
    auto &words = session->session.state<msime::JapaneseDictionary>();
    const bool loaded = words.load(path ? path : "");
    session->session.set_japanese_dictionary(&words);
    session->session.refresh();
    return loaded ? 1 : 0;
}

const char *msime_japanese_notice(MsimeSession *session) {
    if (!session) return "";
    session->buffer = session->session.state<msime::JapaneseDictionary>().notice();
    return session->buffer.c_str();
}

const char *msime_candidate_preedit(MsimeSession *session) {
    if (!session) return "";
    const msime::Session &current = session->session;
    if (const auto prefix = japanese_in(current)) {
        session->buffer = msime::japanese_preedit(current.options(), current.composition().view(), *prefix,
                                                  current.options().japanese_candidate_style);
    } else {
        session->buffer = current.preedit();
    }
    return session->buffer.c_str();
}

int msime_caret(MsimeSession *session) {
    if (!session) return 0;
    const msime::Session &current = session->session;
    if (const auto prefix = japanese_in(current)) {
        return static_cast<int>(msime::japanese_caret(current.options(), current.composition().view(), *prefix,
                                                      current.options().japanese_inline_style));
    }
    return static_cast<int>(current.preedit().size());
}

int msime_move_caret(MsimeSession *session, int delta) {
    if (!session) return 0;
    const auto move = [](msime::Composition &composition, const msime::CompositionEdit &edit, int by) {
        return composition.move_caret(by, edit);
    };
    return edit_japanese(session->session, move, delta) ? 1 : 0;
}

int msime_delete_forward(MsimeSession *session) {
    if (!session) return 0;
    const auto remove = [](msime::Composition &composition, const msime::CompositionEdit &edit, int) {
        return composition.remove_next(edit);
    };
    const std::string chosen(session->session.composition().view().chosen);
    const bool removed = edit_japanese(session->session, remove, 0);
    session->key_commit = removed && !session->session.composing() ? chosen : std::string();
    return removed ? 1 : 0;
}

const char *msime_commit_japanese(MsimeSession *session, int form) {
    if (!session) return "";
    session->buffer.clear();
    const auto prefix = japanese_in(session->session);
    if (!prefix || form < static_cast<int>(Form::Hiragana) || form > static_cast<int>(Form::FullLetters)) {
        return session->buffer.c_str();
    }
    const msime::CompositionView view = session->session.composition().view();
    session->buffer = std::string(view.chosen) + converted(view.literal().substr(*prefix), static_cast<Form>(form));
    session->session.clear_composition();
    return session->buffer.c_str();
}

} // extern "C"
