#include "msime/resources/local_tables.h"
#include "providers/providers.h"

namespace msime {
namespace providers {

namespace {

constexpr size_t kScanned = 8;
constexpr size_t kShown = 3;

} // namespace

std::vector<Offer> emoji(const Query &query) {
    std::vector<Offer> out;
    if (!quanpin_letters(query) || !query.options.mixed_emoji) return out;
    for (const auto &item : query_emoji(query.composition.keys, kScanned)) {
        out.push_back(Offer{item.text, "", static_cast<double>(out.size()), "", 0});
        if (out.size() >= kShown) break;
    }
    return out;
}

} // namespace providers
} // namespace msime
