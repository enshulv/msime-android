#include "msime/capi/japanese.h"

#include "capi/handle.h"
#include "composition/composition.h"
#include "msime/kana.h"
#include "msime/output.h"
#include "msime/punctuation.h"
#include "msime/resources/japanese_dictionary.h"
#include "msime/utf8.h"
#include "query/japanese_input.h"

#include <algorithm>
#include <optional>
#include <string_view>

namespace {

std::optional<size_t> japanese_in(const msime::Session &session) {
    if (!session.composing()) return std::nullopt;
    return msime::japanese_prefix(session.options(), session.composition().view());
}

int caret_in(const msime::Session &session, msime::JapanesePreeditStyle style) {
    if (const auto prefix = japanese_in(session)) {
        return static_cast<int>(msime::japanese_caret(session.options(), session.composition().view(), *prefix, style));
    }
    return static_cast<int>(session.preedit().size());
}

bool edit_japanese(msime::Session &session, bool (*change)(msime::Composition &, const msime::CompositionEdit &, int),
                   int argument) {
    if (!japanese_in(session)) return false;
    return session.edit([&](msime::Composition &composition) {
        return change(composition, msime::japanese_edit(session.options(), composition.view()), argument);
    });
}

std::string converted(const std::string &keys, msime::JapaneseForm form) {
    if (form == msime::JapaneseForm::FullWidthLetters) return msime::to_fullwidth(keys);
    const msime::RomajiResult read = msime::romaji_to_hiragana(keys);
    std::string kana = read.kana;
    if (form == msime::JapaneseForm::Katakana) kana = msime::hiragana_to_katakana(kana);
    if (form == msime::JapaneseForm::HalfWidthKatakana) kana = msime::hiragana_to_halfwidth_katakana(kana);
    return kana + read.pending;
}

struct Voicing {
    std::string_view mark;
    std::string_view plain;
    std::string_view marked;
};

constexpr std::string_view kVoiced = "゛";
constexpr std::string_view kSemiVoiced = "゜";
constexpr Voicing kVoicings[] = {
    {kVoiced, "か", "が"},     {kVoiced, "き", "ぎ"},     {kVoiced, "く", "ぐ"},     {kVoiced, "け", "げ"},
    {kVoiced, "こ", "ご"},     {kVoiced, "さ", "ざ"},     {kVoiced, "し", "じ"},     {kVoiced, "す", "ず"},
    {kVoiced, "せ", "ぜ"},     {kVoiced, "そ", "ぞ"},     {kVoiced, "た", "だ"},     {kVoiced, "ち", "ぢ"},
    {kVoiced, "つ", "づ"},     {kVoiced, "て", "で"},     {kVoiced, "と", "ど"},     {kVoiced, "は", "ば"},
    {kVoiced, "ひ", "び"},     {kVoiced, "ふ", "ぶ"},     {kVoiced, "へ", "べ"},     {kVoiced, "ほ", "ぼ"},
    {kVoiced, "う", "ゔ"},     {kSemiVoiced, "は", "ぱ"}, {kSemiVoiced, "ひ", "ぴ"}, {kSemiVoiced, "ふ", "ぷ"},
    {kSemiVoiced, "へ", "ぺ"}, {kSemiVoiced, "ほ", "ぽ"},
};

std::string kana_before_caret(const msime::Session &session) {
    const msime::CompositionView view = session.composition().view();
    const std::u32string kana = msime::utf8_to_utf32(msime::romaji_to_hiragana(view.literal()).kana);
    const size_t at =
        view.caret == msime::kCaretAtEnd ? kana.size() : std::min(static_cast<size_t>(view.caret), kana.size());
    return at == 0 ? std::string() : msime::utf32_to_utf8(std::u32string(1, kana[at - 1]));
}

void insert_kana(msime::Session &session, const std::string &spelling) {
    session.state<msime::PunctuationPolicy>().interrupt();
    session.edit([&](msime::Composition &composition) {
        composition.insert_kana(spelling, msime::japanese_edit(session.options(), composition.view()));
        return true;
    });
}

std::string voice(msime::Session &session, std::string_view mark) {
    if (!session.composing()) return std::string(mark);
    const std::string before = kana_before_caret(session);
    for (const Voicing &voicing : kVoicings) {
        if (voicing.mark != mark || voicing.plain != before) continue;
        session.edit([&](msime::Composition &composition) {
            const msime::CompositionEdit edit = msime::japanese_edit(session.options(), composition.view());
            composition.move_caret(-1, edit);
            return composition.remove_next(edit);
        });
        insert_kana(session, msime::kana_spelling(voicing.marked));
        return {};
    }
    return session.commit_raw() + std::string(mark);
}

} // namespace

extern "C" {

int msime_input_kana(MsimeSession *session, const char *kana) {
    if (!session || !kana) return 0;
    msime::Session &current = session->session;
    session->key_commit.clear();
    if (!msime::kana_direct(current.options()) || (current.composing() && !japanese_in(current))) return 0;
    const std::string_view key = kana;
    if (key == kVoiced || key == kSemiVoiced) {
        session->key_commit = voice(current, key);
        return 1;
    }
    const std::string spelling = msime::kana_spelling(key);
    if (spelling.empty()) return 0;
    insert_kana(current, spelling);
    return 1;
}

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
    return caret_in(session->session, session->session.options().japanese_inline_style);
}

int msime_candidate_caret(MsimeSession *session) {
    if (!session) return 0;
    return caret_in(session->session, session->session.options().japanese_candidate_style);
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
    const auto chosen = msime::japanese_form_from(form);
    if (!prefix || !chosen) {
        return session->buffer.c_str();
    }
    const msime::CompositionView view = session->session.composition().view();
    session->buffer = std::string(view.chosen) + converted(view.literal().substr(*prefix), *chosen);
    session->session.clear_composition();
    return session->buffer.c_str();
}

} // extern "C"
