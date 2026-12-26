#include "msime/capi/english.h"

#include "capi/handle.h"
#include "composition/composition.h"
#include "pipeline/english.h"
#include "pipeline/finish_composition.h"

#include <algorithm>

using namespace msime;

namespace {

std::string entered(Session &session) {
    const auto &options = session.options();
    const bool zhuyin = options.mode == InputMode::Chinese && options.scheme == InputScheme::Zhuyin;
    if (zhuyin || options.mode == InputMode::English) return pipeline::finish_composition(session);
    const auto before = session.composition_version();
    std::string committed = session.enter();
    if (session.composition_version() != before) committed += pipeline::finish_composition(session);
    return committed;
}

} // namespace

extern "C" {

const char *msime_finish(MsimeSession *session) {
    return msime_finish_at(session, 0);
}

const char *msime_finish_at(MsimeSession *session, int highlight) {
    if (!session) return "";
    session->buffer = pipeline::finish_composition(session->session, static_cast<size_t>(std::max(highlight, 0)));
    return session->buffer.c_str();
}

const char *msime_enter(MsimeSession *session) {
    if (!session) return "";
    Session &owner = session->session;
    if (!owner.composing()) return "";
    const std::string typed = owner.composition().literal();
    const CompositionReading reading = owner.reading();
    session->buffer = entered(owner);
    pipeline::learn_entered(&session->data->words(), owner.options(), &session->english, reading, typed,
                            session->buffer);
    return session->buffer.c_str();
}

} // extern "C"
