#include "msime/syllables.h"
#include "providers/providers.h"
#include "resources/loaded_tables.h"

#include <algorithm>

namespace msime {
namespace providers {

namespace {

constexpr size_t kShown = 1;
constexpr size_t kShortestKeyword = 2;

} // namespace

std::vector<Offer> emoji(const Query &query, const Spelling &spelling) {
    std::vector<Offer> out;
    if (!query.options.mixed_emoji || spelling.full.size() < kShortestKeyword) return out;
    if (is_complete_syllable(spelling.full)) return out;
    const auto &keys = loaded_tables().emoji_keys;
    auto it = std::lower_bound(keys.begin(), keys.end(), spelling.full,
                               [](const auto &entry, const std::string &value) { return entry.key < value; });
    for (; it != keys.end() && it->key == spelling.full && out.size() < kShown; ++it)
        out.push_back(Offer{it->emoji, "", 0, "", 0});
    return out;
}

} // namespace providers
} // namespace msime
