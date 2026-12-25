#include "msime/utf8.h"
#include "providers/providers.h"

namespace msime {
namespace providers {

std::vector<Offer> literal(const Query &query) {
    std::vector<Offer> out;
    const std::string &typed = query.display_raw;
    if (!query.options.uppercase_literal || query.options.mode != InputMode::Chinese ||
        query.options.scheme == InputScheme::NineKey || typed.empty() || typed[0] < 'A' || typed[0] > 'Z') {
        return out;
    }
    for (char ch : typed) {
        if (!is_ascii_letter(ch)) return out;
    }
    out.push_back(Offer{typed, "", 0, "", 0});
    return out;
}

} // namespace providers
} // namespace msime
