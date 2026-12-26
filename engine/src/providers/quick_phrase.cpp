#include "msime/resources/grid.h"
#include "providers/providers.h"

namespace msime {
namespace providers {

namespace {

constexpr size_t kShown = 20;

} // namespace

std::vector<Offer> quick_phrase(const Query &query, const Spelling &spelling) {
    std::vector<Offer> out;
    const QuickPhrases *phrases = query.resources.phrases;
    if (!phrases || !query.options.mixed_quick_phrases || spelling.letters.empty()) return out;
    for (const auto &phrase : phrases->phrases()) {
        if (phrase.code != spelling.letters) continue;
        out.push_back(Offer{phrase.text, "", 0, "", 0});
        if (out.size() >= kShown) break;
    }
    return out;
}

std::vector<Offer> grid_quick_phrase(const Query &query, const std::string &codes) {
    std::vector<Offer> out;
    const QuickPhrases *phrases = query.resources.phrases;
    if (!phrases || !query.options.mixed_quick_phrases || codes.empty()) return out;
    for (const auto &item : phrases->phrases()) {
        if (out.size() >= kShown) break;
        if (grid_encode(query.options.grid, item.code) == codes) out.push_back(Offer{item.text, "", 0, item.code, 0});
    }
    return out;
}

} // namespace providers
} // namespace msime
