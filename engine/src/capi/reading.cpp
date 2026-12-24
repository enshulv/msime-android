#include "capi/handle.h"

using namespace msime;

namespace {

CompositionReading &reading_of(MsimeSession *session) {
    return session->session.state<CompositionReading>();
}

} // namespace

extern "C" {

int msime_reading_count(MsimeSession *session) {
    if (!session) return 0;
    reading_of(session) = session->session.reading();
    return static_cast<int>(reading_of(session).syllables.size());
}

const char *msime_reading_syllable(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &syllables = reading_of(session).syllables;
    if (index < 0 || index >= static_cast<int>(syllables.size())) return "";
    return syllables[index].text.c_str();
}

int msime_reading_syllable_complete(MsimeSession *session, int index) {
    if (!session) return 0;
    const auto &syllables = reading_of(session).syllables;
    if (index < 0 || index >= static_cast<int>(syllables.size())) return 0;
    return syllables[index].complete ? 1 : 0;
}

int msime_reading_has_helpcode(MsimeSession *session) {
    return session && reading_of(session).helpcode ? 1 : 0;
}

int msime_reading_taken_by_mode(MsimeSession *session) {
    return session && reading_of(session).taken_by_mode ? 1 : 0;
}

} // extern "C"
