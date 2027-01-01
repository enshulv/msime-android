#include "msime/capi/peel.h"

#include "capi/handle.h"

#include <algorithm>

extern "C" {

int msime_peel_begin(MsimeSession *session) {
    return session ? static_cast<int>(session->session.begin_peel()) : 0;
}

int msime_peel(MsimeSession *session, int keys) {
    return session && session->session.peel(static_cast<size_t>(std::max(0, keys))) ? 1 : 0;
}

void msime_peel_end(MsimeSession *session) {
    if (session) session->session.end_peel();
}

} // extern "C"
