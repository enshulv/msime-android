#include "arrangement/english.h"

#include "msime/utf8.h"
#include "query/english_listing.h"

#include <algorithm>
#include <cstdint>
#include <numeric>
#include <tuple>
#include <unordered_set>

namespace msime {
namespace arrangement {

namespace {

bool is_phrase(const Candidate &candidate) {
    return candidate.source == Source::EnglishPhrase;
}

struct Place {
    int segment;
    double score;
    int32_t weight;
    size_t size;
    std::string folded;
};

Place place_of(const Candidate &candidate, const std::string &typed) {
    std::string folded = to_lower_ascii(candidate.text);
    const int segment = english_segment(candidate, typed);
    if (is_phrase(candidate)) return {segment, 0.0, 0, 0, std::move(folded)};
    const size_t size = folded.size();
    return {segment, candidate.score, candidate.weight, size, std::move(folded)};
}

void cast_and_dedupe(std::vector<Candidate> &candidates, const std::string &typed) {
    std::vector<Candidate> out;
    std::unordered_set<std::string> seen;
    out.reserve(std::min(candidates.size(), 2 * kEnglishLimit));
    seen.reserve(out.capacity());
    size_t words = 0;
    size_t phrases = 0;
    for (auto &candidate : candidates) {
        size_t &listed = is_phrase(candidate) ? phrases : words;
        if (listed == kEnglishLimit) continue;
        candidate.word = candidate.text;
        candidate.text = follow_case(candidate.word, typed);
        if (!seen.insert(candidate.text).second) continue;
        out.push_back(std::move(candidate));
        ++listed;
    }
    candidates = std::move(out);
}

Candidate as_typed(const std::string &typed) {
    Candidate candidate;
    candidate.text = typed;
    candidate.key = to_lower_ascii(typed);
    candidate.source = Source::Raw;
    candidate.consumed_raw = static_cast<int>(typed.size());
    return candidate;
}

} // namespace

void arrange_english(std::vector<Candidate> &candidates, const std::string &typed) {
    if (candidates.empty()) {
        candidates.push_back(as_typed(typed));
        return;
    }
    const std::string lower = to_lower_ascii(typed);
    std::vector<Place> places;
    places.reserve(candidates.size());
    for (const auto &candidate : candidates) places.push_back(place_of(candidate, lower));
    std::vector<uint32_t> order(candidates.size());
    std::iota(order.begin(), order.end(), 0u);
    std::sort(order.begin(), order.end(), [&](uint32_t i, uint32_t j) {
        const Place &x = places[i];
        const Place &y = places[j];
        return std::tie(x.segment, y.score, y.weight, x.size, x.folded, candidates[i].text) <
               std::tie(y.segment, x.score, x.weight, y.size, y.folded, candidates[j].text);
    });
    std::vector<Candidate> sorted;
    sorted.reserve(candidates.size());
    for (const uint32_t i : order) sorted.push_back(std::move(candidates[i]));
    candidates = std::move(sorted);
    cast_and_dedupe(candidates, typed);
}

void arrange_corrections(std::vector<Candidate> &candidates, const std::string &typed, bool marked) {
    for (auto &candidate : candidates) {
        candidate.source = Source::EnglishCorrection;
        candidate.consumed_raw = static_cast<int>(typed.size());
        candidate.marked = marked;
    }
    cast_and_dedupe(candidates, typed);
    candidates.insert(candidates.begin(), as_typed(typed));
}

} // namespace arrangement
} // namespace msime
