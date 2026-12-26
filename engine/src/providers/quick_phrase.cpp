#include "msime/utf8.h"
#include "providers/providers.h"

namespace msime {
namespace providers {

namespace {

constexpr size_t kShown = 20;

size_t first_digit(const std::string &code) {
    return code.find_first_of("0123456789");
}

} // namespace

std::vector<Offer> quick_phrase(const Query &query) {
    std::vector<Offer> out;
    const QuickPhrases *phrases = query.resources.phrases;
    const std::string &typed = query.composition.keys;
    if (!phrases || !query.options.mixed_quick_phrases || typed.empty() || !is_ascii_letter(typed.front())) return out;
    for (const auto &phrase : phrases->phrases()) {
        const bool whole = phrase.code == typed;
        const bool towards_digit = first_digit(phrase.code) != std::string::npos &&
                                   typed.size() >= first_digit(phrase.code) &&
                                   phrase.code.compare(0, typed.size(), typed) == 0;
        if (!whole && !towards_digit) continue;
        const bool spelled_out = whole || first_digit(typed) != std::string::npos;
        out.push_back(Offer{phrase.text, "", spelled_out ? 1.0 : 0.0, "", 0});
        if (out.size() >= kShown) break;
    }
    return out;
}

} // namespace providers
} // namespace msime
