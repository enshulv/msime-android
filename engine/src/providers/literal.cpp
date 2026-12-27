#include "msime/types/input.h"
#include "msime/utf8.h"
#include "providers/providers.h"

namespace msime {
namespace providers {

std::vector<Offer> literal(const Query &query) {
    std::vector<Offer> out;
    const std::string &typed = query.composition.typed;
    if (!query.traits.uppercase_literal || typed.empty() ||
        !opens_as_written(query.options.uppercase_literal, query.options.mode, typed[0])) {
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
