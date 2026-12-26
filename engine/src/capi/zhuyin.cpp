#include "msime/capi/zhuyin.h"

#include "capi/handle.h"
#include "msime/schemes/zhuyin.h"

using namespace msime;

namespace {

struct LastKey {
    int ordinal = 0;
};

KeyStroke stroke_of(int kind, char ch, unsigned modifiers) {
    KeyStroke stroke;
    const bool known = kind >= 0 && kind <= static_cast<int>(KeyKind::Other);
    stroke.kind = known ? static_cast<KeyKind>(kind) : KeyKind::Other;
    stroke.ch = ch;
    stroke.shift = modifiers & 1u;
    stroke.ctrl = modifiers & 2u;
    stroke.alt = modifiers & 4u;
    stroke.caps_lock = modifiers & 8u;
    return stroke;
}

ZhuyinKeyState state_of(const Session &session, bool list_open) {
    const ZhuyinParse parse = parse_dachen(session.raw());
    return {session.composing(), !parse.open.empty(), !parse.syllables.empty(), session.candidates().size() > 1,
            list_open};
}

bool takes_zhuyin(const Session &session) {
    const SessionOptions &options = session.options();
    return options.scheme == InputScheme::Zhuyin && options.mode == InputMode::Chinese;
}

std::string run(Session &session, const KeyPlan &plan) {
    std::string committed;
    if (plan.commit) committed = session.commit_raw();
    if (plan.erase) session.backspace();
    if (plan.clear) session.clear_composition();
    if (plan.type == ' ')
        committed += session.space();
    else if (plan.type)
        committed += session.input_letter(plan.type).committed;
    return committed + plan.text;
}

} // namespace

extern "C" {

int msime_zhuyin_key(MsimeSession *session, int kind, char ch, unsigned modifiers, int list_open) {
    if (!session) return static_cast<int>(KeyOutcome::Pass);
    Session &owner = session->session;
    session->key_commit.clear();
    if (!takes_zhuyin(owner)) return static_cast<int>(KeyOutcome::Pass);
    const KeyPlan plan = plan_zhuyin_key(stroke_of(kind, ch, modifiers), state_of(owner, list_open != 0));
    owner.state<LastKey>().ordinal = plan.ordinal;
    session->key_commit = run(owner, plan);
    return static_cast<int>(plan.outcome);
}

int msime_zhuyin_active(MsimeSession *session) {
    return session && takes_zhuyin(session->session) ? 1 : 0;
}

int msime_zhuyin_key_ordinal(MsimeSession *session) {
    return session ? session->session.state<LastKey>().ordinal : 0;
}

} // extern "C"
