#include "msime/capi/punctuation.h"

#include "capi/handle.h"
#include "msime/output.h"
#include "msime/punctuation.h"
#include "pipeline/typed_punctuation.h"

using namespace msime;

namespace {

PunctuationContext context_of(const char *before, const char *after, int caps_lock, unsigned long long now_ms) {
    PunctuationContext context;
    if (before) context.before = before;
    if (after) context.after = after;
    context.caps_lock = caps_lock != 0;
    context.now_ms = now_ms;
    return context;
}

const PunctuationEdit &last_edit(MsimeSession *session) {
    return session->session.state<PunctuationEdit>();
}

} // namespace

extern "C" {

int msime_punctuation_press(MsimeSession *session, char ch, const char *before, const char *after, int caps_lock,
                            unsigned long long now_ms) {
    return msime_punctuation_press_at(session, ch, before, after, caps_lock, now_ms, 0);
}

int msime_punctuation_press_at(MsimeSession *session, char ch, const char *before, const char *after, int caps_lock,
                               unsigned long long now_ms, int highlight) {
    if (!session) return 0;
    Session &owner = session->session;
    PunctuationContext context = context_of(before, after, caps_lock, now_ms);
    context.highlight = static_cast<size_t>(std::max(highlight, 0));
    PunctuationEdit edit = pipeline::type_punctuation(owner, owner.state<PunctuationPolicy>(), owner.state<ShownText>(),
                                                      ch, std::move(context));
    owner.state<PunctuationEdit>() = std::move(edit);
    return 1;
}

int msime_punctuation_space(MsimeSession *session, const char *before, int caps_lock, unsigned long long now_ms) {
    if (!session) return 0;
    Session &owner = session->session;
    std::optional<PunctuationEdit> edit;
    if (!owner.composing())
        edit = owner.state<PunctuationPolicy>().space(owner.options(), context_of(before, nullptr, caps_lock, now_ms));
    owner.state<PunctuationEdit>() = edit.value_or(PunctuationEdit{});
    return edit ? 1 : 0;
}

const char *msime_edit_replaces(MsimeSession *session) {
    return session ? last_edit(session).replaces.c_str() : "";
}

const char *msime_edit_insert(MsimeSession *session) {
    return session ? last_edit(session).insert.c_str() : "";
}

const char *msime_edit_closing(MsimeSession *session) {
    return session ? last_edit(session).closing.c_str() : "";
}

int msime_edit_moves_right(MsimeSession *session) {
    return session && last_edit(session).move_right ? 1 : 0;
}

void msime_punctuation_interrupt(MsimeSession *session) {
    if (session) session->session.state<PunctuationPolicy>().interrupt();
}

void msime_punctuation_forget_pairs(MsimeSession *session) {
    if (session) session->session.state<PunctuationPolicy>().forget_pairs();
}

void msime_punctuation_deleted(MsimeSession *session, const char *before) {
    if (session) session->session.state<PunctuationPolicy>().deleted(before ? before : "");
}

const char *msime_punctuation(MsimeSession *session, char ch) {
    if (!session) return "";
    Session &owner = session->session;
    session->buffer = pipeline::standalone_mark(owner.state<PunctuationPolicy>(), ch, owner.options());
    return session->buffer.c_str();
}

const char *msime_closing_pair(MsimeSession *session, char ch) {
    if (!session) return "";
    const SessionOptions &options = session->session.options();
    session->buffer = closing_pair_for_key(ch, options);
    return session->buffer.c_str();
}

void msime_reset_punctuation(MsimeSession *session) {
    if (session) session->session.state<PunctuationPolicy>().reset();
}

} // extern "C"
