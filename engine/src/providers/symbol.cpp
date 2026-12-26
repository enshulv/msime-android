#include "msime/resources/local_tables.h"
#include "providers/providers.h"

namespace msime {
namespace providers {

namespace {

constexpr size_t kShown = 3;
constexpr size_t kShortestKeyword = 2;

} // namespace

std::vector<Offer> symbol(const Query &query, const Spelling &spelling) {
    std::vector<Offer> out;
    if (!query.options.symbol_mixed_input || spelling.letters.size() < kShortestKeyword) return out;
    std::vector<std::string> found = mixable_symbols(spelling.full, kShown);
    if (found.empty()) found = mixable_symbols(spelling.letters, kShown);
    for (auto &text : found) out.push_back(Offer{std::move(text), "", 0, "", 0});
    return out;
}

} // namespace providers
} // namespace msime
