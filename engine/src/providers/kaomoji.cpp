#include "msime/resources/local_tables.h"
#include "providers/providers.h"

#include <algorithm>

namespace msime {
namespace providers {

namespace {

constexpr size_t kShown = 3;
constexpr size_t kShortestKeyword = 2;

} // namespace

std::vector<Offer> kaomoji(const Query &query, const Spelling &spelling) {
    std::vector<Offer> out;
    if (!query.options.mixed_kaomoji) return out;
    const auto add = [&](const std::string &keyword) {
        if (keyword.size() < kShortestKeyword) return;
        for (const auto &item : query_kaomoji(keyword, kShown)) {
            const bool listed =
                std::any_of(out.begin(), out.end(), [&](const Offer &o) { return o.text == item.text; });
            if (!listed && out.size() < kShown) out.push_back(Offer{item.text, "", 0, "", 0});
        }
    };
    add(spelling.full);
    if (spelling.letters != spelling.full) add(spelling.letters);
    return out;
}

} // namespace providers
} // namespace msime
