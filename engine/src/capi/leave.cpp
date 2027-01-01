#include "msime/capi/leave.h"

#include "capi/handle.h"
#include "composition/composition.h"
#include "msime/capi/english.h"
#include "msime/capi/zhuyin.h"
#include "msime/types/bridge_enums.h"
#include "msime/types/scheme_traits.h"
#include "pipeline/english.h"
#include "pipeline/finish_composition.h"
#include "pipeline/learning_ops.h"

#include <algorithm>

using namespace msime;

namespace {

struct Left {
    std::string text;
    bool drops_shown = false;
    bool passes_key = false;
    std::string spelled = {};
};

std::string unseparated(std::string spelling) {
    spelling.erase(
        std::remove_if(spelling.begin(), spelling.end(), [](char mark) { return mark == '\'' || mark == ' '; }),
        spelling.end());
    return spelling;
}

std::string cleared(Session &session) {
    const std::string picked = session.release_picks();
    session.clear_composition();
    return picked;
}

bool types_pinyin(const Session &owner) {
    const SessionOptions &options = owner.options();
    return options.mode == InputMode::Chinese && traits_of(options.scheme).spells_pinyin &&
           owner.reading().mode == '\0';
}

bool leaves_letters(MsimeSession *session) {
    Session &owner = session->session;
    const SessionOptions &options = owner.options();
    return options.mode != InputMode::Japanese && traits_of(options.scheme).keeps_letters &&
           !msime_zhuyin_active(session) && owner.reading().mode == '\0';
}

Left entered(MsimeSession *session) {
    const bool whole = msime_zhuyin_active(session);
    const std::string text = msime_enter(session);
    return {text, whole && text.empty()};
}

std::string shown_letters(Session &owner) {
    const std::string picked = owner.release_picks();
    std::string letters = owner.preedit();
    letters = unseparated(letters.substr(0, letters.find('|')));
    owner.clear_composition();
    return picked + letters;
}

Left letters_entered(MsimeSession *owner) {
    Session &session = owner->session;
    const std::string picked = session.release_picks();
    const std::string typed = session.composition().literal();
    const CompositionReading reading = session.reading();
    const std::string text = session.commit_raw();
    pipeline::learn_entered(&owner->data->words(), session.options(), &owner->english, reading, typed, text,
                            pipeline::seconds_of(session.now()));
    return {picked + text};
}

Left confirmed(MsimeSession *session) {
    Session &owner = session->session;
    if (!owner.composing()) return {{}, false, true};
    const bool confirms_only =
        msime_zhuyin_active(session) || owner.options().mode == InputMode::Japanese || owner.reading().mode != '\0';
    if (confirms_only) return entered(session);
    if (!types_pinyin(owner)) return {msime_enter(session), false, true};
    if (owner.composition().view().origin == CompositionOrigin::Grid) return {shown_letters(owner)};
    return letters_entered(session);
}

Left hardware_confirmed(MsimeSession *session) {
    Session &owner = session->session;
    if (owner.composition().view().origin == CompositionOrigin::Grid) return confirmed(session);
    const bool as_typed = owner.options().mode == InputMode::Chinese && !owner.reading().taken_by_mode;
    return {as_typed ? owner.commit_raw() : std::string(msime_enter(session))};
}

Left full_pinyin_requested(MsimeSession *session) {
    Session &owner = session->session;
    std::string pinyin;
    for (const auto &syllable : owner.reading().syllables) pinyin += syllable.text;
    const std::string typed(owner.composition().view().literal());
    const bool mixed_case = !owner.reading().helpcode &&
                            std::any_of(typed.begin(), typed.end(), [](char key) { return key >= 'A' && key <= 'Z'; });
    if (pinyin.empty() || mixed_case) return hardware_confirmed(session);
    const std::string picked = owner.release_picks();
    owner.clear_composition();
    return {picked + pinyin};
}

Left soft_keyboard_took_over(MsimeSession *session) {
    const std::string keys = msime_raw(session);
    const std::string typed = session->session.release_picks() + keys;
    session->session.clear_composition();
    return {typed};
}

Left field_left(MsimeSession *session) {
    Session &owner = session->session;
    if (!owner.composing()) return {};
    const bool grid = owner.composition().view().origin == CompositionOrigin::Grid;
    if (!grid && !leaves_letters(session)) return {cleared(owner)};
    const bool pinyin = types_pinyin(owner);
    const std::string picked = owner.release_picks();
    Left left{grid ? owner.preedit() : owner.composition().literal()};
    if (pinyin) {
        left.text = unseparated(std::move(left.text));
        left.spelled = picked + unseparated(owner.preedit(PreeditForm::FullPinyin));
    }
    left.text = picked + left.text;
    owner.clear_composition();
    return left;
}

Left input_switched(MsimeSession *session) {
    Session &owner = session->session;
    if (owner.composing() && owner.reading().mode != '\0') return {cleared(owner), true};
    return field_left(session);
}

Left depart(MsimeSession *session, Departure departure, size_t highlight) {
    switch (departure) {
    case Departure::InputSwitched: return input_switched(session);
    case Departure::Confirmed: return confirmed(session);
    case Departure::HardwareConfirmed: return hardware_confirmed(session);
    case Departure::FullPinyinRequested: return full_pinyin_requested(session);
    case Departure::TextInserted: return {pipeline::finish_composition(session->session, highlight)};
    case Departure::SoftKeyboardTookOver: return soft_keyboard_took_over(session);
    case Departure::FieldLeft: return field_left(session);
    case Departure::Cancelled:
    case Departure::NewInput:
    case Departure::Replaced: return {cleared(session->session)};
    }
    return {};
}

} // namespace

extern "C" {

const char *msime_leave(MsimeSession *session, int departure, int highlight, int *drops_shown, int *passes_key,
                        const char **spelled) {
    Left left;
    const auto chosen = departure_from(departure);
    if (session && chosen) left = depart(session, *chosen, static_cast<size_t>(std::max(highlight, 0)));
    if (drops_shown) *drops_shown = left.drops_shown ? 1 : 0;
    if (passes_key) *passes_key = left.passes_key ? 1 : 0;
    if (spelled) *spelled = "";
    if (!session) return "";
    session->spelled = std::move(left.spelled);
    if (spelled) *spelled = session->spelled.c_str();
    session->buffer = std::move(left.text);
    return session->buffer.c_str();
}

} // extern "C"
