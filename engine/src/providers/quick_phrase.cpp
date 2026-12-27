#include "msime/resources/dictionary.h"
#include "msime/resources/grid.h"
#include "msime/utf8.h"
#include "providers/providers.h"

#include <algorithm>
#include <limits>

namespace msime {
namespace providers {

namespace {

constexpr size_t kShown = 20;

template <class Whole, class Completion, class Take>
void list_phrases(const QuickPhrases &phrases, Whole whole, Completion completion, Take take) {
    std::vector<const QuickPhrase *> heaviest;
    heaviest.reserve(phrases.phrases().size());
    for (const auto &phrase : phrases.phrases()) heaviest.push_back(&phrase);
    std::stable_sort(heaviest.begin(), heaviest.end(),
                     [](const QuickPhrase *a, const QuickPhrase *b) { return a->weight > b->weight; });
    size_t taken = 0;
    for (const bool wanted : {true, false}) {
        for (const QuickPhrase *phrase : heaviest) {
            if (taken >= kShown) return;
            const size_t digit = phrase->code.find_first_of("0123456789");
            const bool is_whole = whole(phrase->code, digit);
            if (wanted ? !is_whole : is_whole || digit == std::string::npos || !completion(phrase->code, digit))
                continue;
            take(*phrase, is_whole);
            ++taken;
        }
    }
}

} // namespace

std::vector<Offer> quick_phrase(const Query &query, const Spelling &) {
    std::vector<Offer> out;
    const QuickPhrases *phrases = query.resources.phrases;
    const std::string &typed = query.composition.keys;
    if (!phrases || !query.options.mixed_quick_phrases || typed.empty() || !is_ascii_letter(typed.front())) return out;
    const bool typed_a_digit = typed.find_first_of("0123456789") != std::string::npos;
    list_phrases(
        *phrases, [&](const std::string &code, size_t) { return code == typed; },
        [&](const std::string &code, size_t digit) {
            return typed.size() >= digit && code.compare(0, typed.size(), typed) == 0;
        },
        [&](const QuickPhrase &phrase, bool whole) {
            out.push_back(Offer{phrase.text, "", 0, whole || typed_a_digit ? std::string() : phrase.code, 0});
        });
    return out;
}

GridPhrases grid_quick_phrase(const Query &query, const std::string &codes, size_t pack_limit) {
    GridPhrases out;
    if (!query.options.mixed_quick_phrases || codes.empty()) return out;
    const auto spells = [&](const std::string &letters) { return grid_encode(query.options.grid, letters) == codes; };
    const Dictionary *dictionary = query.resources.dictionary;
    if (dictionary && dictionary->pack_phrases()) {
        for (const auto &phrase : dictionary->pack_phrases()->rows()) {
            if (out.completions.size() >= pack_limit) break;
            if (spells(phrase.code)) out.completions.push_back(Offer{phrase.text, "", 0, phrase.code, 0});
        }
    }
    const QuickPhrases *phrases = query.resources.phrases;
    if (!phrases) return out;
    list_phrases(
        *phrases, [&](const std::string &code, size_t digit) { return digit == std::string::npos && spells(code); },
        [&](const std::string &code, size_t digit) { return spells(code.substr(0, digit)); },
        [&](const QuickPhrase &phrase, bool whole) {
            (whole ? out.whole : out.completions).push_back(Offer{phrase.text, "", 0, phrase.code, 0});
        });
    return out;
}

std::vector<PlacedOffer> pack_phrase(const Query &query, size_t limit) {
    std::vector<PlacedOffer> out;
    const Dictionary *dictionary = query.resources.dictionary;
    const std::string typed = to_lower_ascii(query.composition.keys);
    if (!dictionary || !dictionary->pack_phrases() || !query.options.mixed_quick_phrases || typed.empty()) return out;
    std::vector<const PackPhrase *> matches;
    for (const auto &phrase : dictionary->pack_phrases()->rows()) {
        if (phrase.code == typed) matches.push_back(&phrase);
    }
    const auto rank = [](const PackPhrase *phrase) {
        return phrase->position > 0 ? phrase->position : std::numeric_limits<int>::max();
    };
    std::stable_sort(matches.begin(), matches.end(),
                     [&](const PackPhrase *a, const PackPhrase *b) { return rank(a) < rank(b); });
    if (matches.size() > limit) matches.resize(limit);
    for (const PackPhrase *phrase : matches) {
        out.push_back({Offer{phrase->text, "", 0, std::string(), 0}, phrase->position});
    }
    return out;
}

} // namespace providers
} // namespace msime
