#include "msime/capi/english.h"

#include "capi/handle.h"
#include "composition/composition.h"
#include "pipeline/english.h"

using namespace msime;

namespace {

std::string finish_composition(Session &session) {
    if (!session.composing()) return {};
    return session.options().mode == InputMode::English ? session.commit_raw() : session.space();
}

} // namespace

extern "C" {

const char *msime_finish(MsimeSession *session) {
    if (!session) return "";
    session->buffer = finish_composition(session->session);
    return session->buffer.c_str();
}

const char *msime_enter(MsimeSession *session) {
    if (!session) return "";
    Session &owner = session->session;
    if (!owner.composing()) return "";
    const std::string typed = owner.composition().literal();
    const CompositionReading reading = owner.reading();
    session->buffer = owner.enter();
    pipeline::learn_entered(&session->data->words(), owner.options(), &session->english, reading, typed,
                            session->buffer);
    return session->buffer.c_str();
}

} // extern "C"
