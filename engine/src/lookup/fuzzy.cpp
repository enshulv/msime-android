#include "msime/lookup/fuzzy.h"

#include "msime/syllables.h"

#include <algorithm>
#include <utility>

namespace msime {

namespace {

std::pair<std::string, std::string> split_initial_final(const std::string &syllable) {
    std::string initial;
    if (syllable.rfind("zh", 0) == 0 || syllable.rfind("ch", 0) == 0 || syllable.rfind("sh", 0) == 0) {
        initial = syllable.substr(0, 2);
    } else if (!syllable.empty() && std::string("bpmfdtnlgkhjqxrzcsyw").find(syllable[0]) != std::string::npos) {
        initial = syllable.substr(0, 1);
    }
    return {initial, syllable.substr(initial.size())};
}

struct Pair {
    const char *a;
    const char *b;
    FuzzyRule rule;
};

} // namespace

std::vector<std::string> fuzzy_syllables(const std::string &syllable, uint32_t rules) {
    static const Pair kInitials[] = {{"z", "zh", kFuzzyZZh}, {"c", "ch", kFuzzyCCh}, {"s", "sh", kFuzzySSh},
                                     {"n", "l", kFuzzyNL},   {"f", "h", kFuzzyFH},   {"r", "l", kFuzzyRL}};
    static const Pair kFinals[] = {{"an", "ang", kFuzzyAnAng},
                                   {"en", "eng", kFuzzyEnEng},
                                   {"in", "ing", kFuzzyInIng},
                                   {"ian", "iang", kFuzzyIanIang},
                                   {"uan", "uang", kFuzzyUanUang}};
    if (rules == 0) return {syllable};
    const auto &legal = intact_syllable_set();
    // An illegal spelling that is still a prefix of a legal syllable is an
    // unfinished input, not a fuzzy reading.
    if (!legal.count(syllable) && is_pinyin_prefix(syllable)) return {syllable};

    const auto parts = split_initial_final(syllable);
    std::vector<std::string> starts{parts.first}, ends{parts.second}, result;
    for (const auto &pair : kInitials) {
        if (!(rules & pair.rule)) continue;
        if (parts.first == pair.a)
            starts.emplace_back(pair.b);
        else if (parts.first == pair.b)
            starts.emplace_back(pair.a);
    }
    for (const auto &pair : kFinals) {
        if (!(rules & pair.rule)) continue;
        if (parts.second == pair.a)
            ends.emplace_back(pair.b);
        else if (parts.second == pair.b)
            ends.emplace_back(pair.a);
    }
    for (const auto &start : starts) {
        for (const auto &end : ends) {
            std::string candidate = start + end;
            if (legal.count(candidate) == 0) continue;
            if (std::find(result.begin(), result.end(), candidate) == result.end()) {
                result.push_back(candidate);
            }
        }
    }
    if (result.empty()) result.push_back(syllable);
    return result;
}

std::vector<std::vector<std::string>> fuzzy_segment_variants(const std::vector<std::string> &segments, uint32_t rules,
                                                             size_t limit) {
    std::vector<std::vector<std::string>> variants{{}};
    for (const auto &segment : segments) {
        std::vector<std::string> options = fuzzy_syllables(segment, rules);
        std::vector<std::vector<std::string>> next;
        for (const auto &prefix : variants) {
            for (const auto &option : options) {
                auto path = prefix;
                path.push_back(option);
                next.push_back(std::move(path));
                if (next.size() >= limit) break;
            }
            if (next.size() >= limit) break;
        }
        variants = std::move(next);
    }
    return variants;
}

} // namespace msime
