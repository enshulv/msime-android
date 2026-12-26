#include "msime/capi/correction.h"
#include "capi/handle.h"

extern "C" {

int msime_candidate_marked(MsimeSession *session, int index) {
    if (!session) return 0;
    const auto &list = session->session.candidates();
    if (index < 0 || index >= static_cast<int>(list.size())) return 0;
    return list[index].marked ? 1 : 0;
}

} // extern "C"
