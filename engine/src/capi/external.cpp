#include "arrangement/externals.h"
#include "capi/handle.h"
#include "msime/types/external_placement.h"

using namespace msime;

extern "C" {

int msime_submit_candidate(MsimeSession *session, unsigned long long version, const char *source, const char *text,
                           const char *annotation, int placement) {
    if (!session || !source || !text) return 0;
    if (placement < static_cast<int>(ExternalPlacement::Second) ||
        placement > static_cast<int>(ExternalPlacement::PageEnd))
        return 0;
    Session &owner = session->session;
    if (!owner.composing() || version != owner.composition_version()) return 0;
    auto &externals = owner.state<arrangement::ExternalList>();
    if (!externals.submit(version,
                          {source, text, annotation ? annotation : "", static_cast<ExternalPlacement>(placement)}))
        return 0;
    owner.republish();
    return 1;
}

int msime_withdraw_candidate(MsimeSession *session, unsigned long long version, const char *source) {
    if (!session || !source) return 0;
    Session &owner = session->session;
    if (version != owner.composition_version()) return 0;
    if (!owner.state<arrangement::ExternalList>().withdraw(version, source)) return 0;
    owner.republish();
    return 1;
}

} // extern "C"
