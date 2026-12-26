#include "msime/capi/english.h"
#include "msime/capi/zhuyin.h"

#include "capi/handle.h"
#include "composition/composition.h"
#include "pipeline/english.h"
#include "pipeline/finish_composition.h"
#include "pipeline/learning_ops.h"

#include <algorithm>
#include <memory>

using namespace msime;

namespace {

std::string entered(Session &session) {
    const auto &offered = session.candidates();
    if (session.options().mode == InputMode::English ||
        (!session.reading().taken_by_mode && !offered.empty() && offered.front().spaced))
        return pipeline::finish_composition(session);
    const auto before = session.composition_version();
    std::string committed = session.enter();
    if (session.composition_version() != before) committed += pipeline::finish_composition(session);
    return committed;
}

} // namespace

extern "C" {

int msime_load_english_phrases(MsimeSession *session, const char *path) {
    if (!session) return 0;
    auto phrases = std::make_shared<EnglishPhrases>();
    const bool loaded = path && phrases->load(path);
    session->english.use_phrases(loaded ? std::move(phrases) : nullptr);
    session->session.refresh();
    return loaded ? 1 : 0;
}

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
    session->buffer = msime_zhuyin_active(session) ? owner.commit_raw() : entered(owner);
    pipeline::learn_entered(&session->data->words(), owner.options(), &session->english, reading, typed,
                            session->buffer, pipeline::seconds_of(owner.now()));
    return session->buffer.c_str();
}

} // extern "C"
