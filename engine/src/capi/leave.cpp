#include "msime/capi/leave.h"

#include "capi/handle.h"
#include "composition/composition.h"
#include "msime/capi/english.h"
#include "msime/capi/zhuyin.h"
#include "msime/types/bridge_enums.h"
#include "msime/types/scheme_traits.h"
#include "pipeline/finish_composition.h"

#include <algorithm>

using namespace msime;

namespace {

struct Left {
    std::string text;
    bool drops_shown = false;
    bool passes_key = false;
};

std::string cleared(Session &session) {
    session.clear_composition();
    return {};
}

Left switched_language(MsimeSession *session) {
    Session &owner = session->session;
    if (!owner.composing()) return {};
    const SessionOptions &options = owner.options();
    const bool spelled = options.mode != InputMode::Japanese && traits_of(options.scheme).keeps_letters &&
                         !msime_zhuyin_active(session) && owner.reading().mode == '\0';
    return {spelled ? owner.commit_raw() : cleared(owner)};
}

Left confirmed(MsimeSession *session) {
    Session &owner = session->session;
    if (!owner.composing()) return {{}, false, true};
    const bool whole = msime_zhuyin_active(session);
    const bool confirms_only = whole || owner.options().mode == InputMode::Japanese || owner.reading().mode != '\0';
    const std::string text = msime_enter(session);
    return {text, whole && text.empty(), !confirms_only};
}

Left hardware_confirmed(MsimeSession *session) {
    Session &owner = session->session;
    const bool as_typed = owner.options().mode == InputMode::Chinese && !owner.reading().taken_by_mode;
    return {as_typed ? owner.commit_raw() : std::string(msime_enter(session))};
}

Left full_pinyin_requested(MsimeSession *session) {
    Session &owner = session->session;
    std::string pinyin;
    for (const auto &syllable : owner.reading().syllables) pinyin += syllable.text;
    if (pinyin.empty()) return hardware_confirmed(session);
    owner.clear_composition();
    return {pinyin};
}

Left soft_keyboard_took_over(MsimeSession *session) {
    const std::string typed = msime_raw(session);
    session->session.clear_composition();
    return {typed};
}

Left depart(MsimeSession *session, Departure departure, size_t highlight) {
    switch (departure) {
    case Departure::LanguageSwitched: return switched_language(session);
    case Departure::Confirmed: return confirmed(session);
    case Departure::HardwareConfirmed: return hardware_confirmed(session);
    case Departure::FullPinyinRequested: return full_pinyin_requested(session);
    case Departure::TextInserted: return {pipeline::finish_composition(session->session, highlight)};
    case Departure::SoftKeyboardTookOver: return soft_keyboard_took_over(session);
    case Departure::Cancelled:
    case Departure::NewInput:
    case Departure::FieldLeft:
    case Departure::Replaced: return {cleared(session->session)};
    }
    return {};
}

} // namespace

extern "C" {

const char *msime_leave(MsimeSession *session, int departure, int highlight, int *drops_shown, int *passes_key) {
    Left left;
    const auto chosen = departure_from(departure);
    if (session && chosen) left = depart(session, *chosen, static_cast<size_t>(std::max(highlight, 0)));
    if (drops_shown) *drops_shown = left.drops_shown ? 1 : 0;
    if (passes_key) *passes_key = left.passes_key ? 1 : 0;
    if (!session) return "";
    session->buffer = std::move(left.text);
    return session->buffer.c_str();
}

} // extern "C"
