#include "msime/resources/grid.h"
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

std::vector<Offer> quick_phrase(const Query &query, const Spelling &) {
    std::vector<Offer> out;
    const QuickPhrases *phrases = query.resources.phrases;
    const std::string &typed = query.composition.keys;
    if (!phrases || !query.options.mixed_quick_phrases || typed.empty() || !is_ascii_letter(typed.front())) return out;
    for (const bool whole : {true, false}) {
        for (const auto &phrase : phrases->phrases()) {
            if (out.size() >= kShown) return out;
            const bool towards_digit = first_digit(phrase.code) != std::string::npos &&
                                       typed.size() >= first_digit(phrase.code) &&
                                       phrase.code.compare(0, typed.size(), typed) == 0;
            if (whole ? phrase.code != typed : phrase.code == typed || !towards_digit) continue;
            const bool spelled_out = whole || first_digit(typed) != std::string::npos;
            out.push_back(Offer{phrase.text, "", 0, spelled_out ? std::string() : phrase.code, 0});
        }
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
