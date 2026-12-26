#include "arrangement/externals.h"
#include "capi/handle.h"
#include "msime/output.h"
#include "msime/types/external_placement.h"
#include "msime/utf8.h"
#include "pipeline/local_candidates.h"

using namespace msime;

namespace {

void name_by_stored_words(Session &owner, arrangement::External &selection) {
    const ShownText &shown = owner.state<ShownText>();
    const auto stored = [&](const std::string &word) { return shown.stored(owner.candidates(), word); };
    std::string pool;
    for (const auto &word : split(selection.annotation, ' ')) pool += (pool.empty() ? "" : " ") + stored(word);
    selection.annotation = pool;
    selection.text = stored(selection.text);
}

} // namespace

extern "C" {

int msime_submit_candidate(MsimeSession *session, unsigned long long version, const char *source, const char *text,
                           const char *annotation, int placement) {
    if (!session || !source || !text) return 0;
    if (placement < static_cast<int>(ExternalPlacement::Second) ||
        placement > static_cast<int>(ExternalPlacement::Promote))
        return 0;
    Session &owner = session->session;
    if (!owner.composing() || version != owner.composition_version()) return 0;
    auto &externals = owner.state<arrangement::ExternalList>();
    arrangement::External incoming{source, text, annotation ? annotation : "",
                                   static_cast<ExternalPlacement>(placement),
                                   pipeline::reading_key(owner.reading(), owner.raw())};
    if (incoming.placement == ExternalPlacement::Promote)
        name_by_stored_words(owner, incoming);
    else
        incoming.text = owner.state<ShownText>().simplified_word(incoming.text, owner.options());
    if (!externals.submit(version, incoming)) return 0;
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
