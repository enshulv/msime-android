#include "msime/capi/correction.h"
#include "capi/handle.h"
#include "msime/output.h"

extern "C" {

int msime_candidate_marked(MsimeSession *session, int index) {
    if (!session) return 0;
    auto &shown = session->session.state<msime::ShownText>();
    const msime::Candidate *word =
        index < 0 ? nullptr : shown.word(session->session.candidates(), static_cast<size_t>(index));
    return word && word->marked ? 1 : 0;
}

} // extern "C"
