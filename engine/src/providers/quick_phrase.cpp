#include "providers/providers.h"

namespace msime {
namespace providers {

namespace {

constexpr size_t kShown = 8;

} // namespace

std::vector<Offer> quick_phrase(const Query &query) {
    std::vector<Offer> out;
    const QuickPhrases *phrases = query.resources.phrases;
    if (!quanpin_letters(query) || !phrases || !query.options.mixed_quick_phrases) return out;
    for (const auto &item : phrases->query(query.composition.keys, kShown))
        out.push_back(Offer{item.text, "", 0, "", 0});
    return out;
}

} // namespace providers
} // namespace msime
