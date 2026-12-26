#include "lookup/correction.h"

#include <algorithm>
#include <cmath>

namespace msime {

namespace {

constexpr double kBase = 20.0;
constexpr double kPerError = 4.0;
constexpr double kPerCost = 0.25;
constexpr double kPartialBase = 1.0;
constexpr double kSentenceStep = 0.01;
constexpr double kFrequencyScale = 0.01;
constexpr double kLearnedFloor = 0.1;
constexpr size_t kWordsPerReading = 8;
constexpr size_t kPrefixWords = 6;
constexpr int64_t kAbbreviationRarity = 1000;
constexpr double kYieldStep = 0.1;
constexpr double kYieldedOrder = 0.001;

double tier(const CorrectedReading &reading) {
    return kBase - kPerError * reading.errors - kPerCost * reading.cost;
}

double frequency(double weight) {
    return std::min(kLearnedFloor, kFrequencyScale * std::log10(std::max(weight, 0.0) + 1.0));
}

[[maybe_unused]] const WordItem &word(const WordItem &item) {
    return item;
}
[[maybe_unused]] const WordItem &word(const WordItem *item) {
    return *item;
}

std::string canonical_key_of(const Segments &syllables, size_t count) {
    Segments canonical;
    for (size_t i = 0; i < count; ++i) canonical.push_back(canonical_umlaut(syllables[i]));
    return join_key(canonical);
}

std::string spelled_as_typed(const std::string &input, const std::vector<int> &offsets) {
    std::string out;
    int start = 0;
    for (const int end : offsets) {
        if (!out.empty()) out.push_back(' ');
        out += input.substr(static_cast<size_t>(start), static_cast<size_t>(end - start));
        start = end;
    }
    return out;
}

struct Builder {
    const std::string &input;
    const Dictionary &dict;
    const UserDictionary &user;
    const DecodeOptions &options;
    std::vector<Candidate> out;

    void add_whole(const CorrectedReading &reading, const std::string &text, const std::string &key, double score,
                   int32_t weight, double learned = 0) {
        Candidate candidate = corrected_candidate(input, reading, text, key, options);
        candidate.score = score;
        candidate.weight = weight;
        if (learned > 0) {
            candidate.score += kLearnedFloor + frequency(learned) / 2;
            candidate.is_user = true;
        }
        out.push_back(std::move(candidate));
    }

    bool add_words(const CorrectedReading &reading) {
        const std::string key = canonical_key_of(reading.syllables, reading.syllables.size());
        const size_t before = out.size();
        size_t taken = 0;
        for (const auto &entry : dict.lookup(key)) {
            const WordItem &item = word(entry);
            add_whole(reading, item.value, key, tier(reading) + frequency(item.score_weight()),
                      static_cast<int32_t>(item.score_weight()), item.effective < 0 ? 0 : item.score_weight());
            if (++taken >= kWordsPerReading) break;
        }
        return out.size() > before;
    }

    void add_sentence(const CorrectedReading &reading) {
        if (!options.sentence_enabled || reading.syllables.size() < 2) return;
        DecodeOptions plain = options;
        plain.fuzzy_rules = 0;
        for (const auto &candidate : decode_readings({reading.syllables}, {}, 0, dict, user, plain)) {
            if (candidate.source != Source::Sentence) continue;
            add_whole(reading, candidate.text, candidate.key, tier(reading) - kSentenceStep, candidate.weight);
        }
    }

    void add_leading_words(const CorrectedReading &reading) {
        for (size_t count = 1; count < reading.syllables.size(); ++count) {
            const std::string key = canonical_key_of(reading.syllables, count);
            size_t taken = 0;
            for (const auto &entry : dict.lookup(key)) {
                const WordItem &item = word(entry);
                const double score = kPartialBase + tier(reading) / kBase + frequency(item.score_weight());
                Candidate row;
                row.text = item.value;
                row.key = key;
                row.source = Source::Correction;
                row.score = score;
                row.consumed_raw = reading.offsets[count - 1];
                row.whole = false;
                row.weight = item.weight;
                out.push_back(std::move(row));
                if (++taken >= kPrefixWords) break;
            }
        }
    }
};

} // namespace

Candidate corrected_candidate(const std::string &input, const CorrectedReading &reading, const std::string &text,
                              const std::string &key, const DecodeOptions &options) {
    Candidate candidate;
    candidate.text = text;
    candidate.key = key;
    candidate.source = Source::Correction;
    candidate.consumed_raw = static_cast<int>(input.size());
    candidate.marked = options.correction_marker;
    candidate.spelling = spelled_as_typed(input, reading.offsets);
    return candidate;
}

std::vector<Candidate> decode_corrections(const std::string &input, const Dictionary &dict, const UserDictionary &user,
                                          const DecodeOptions &options) {
    if (!options.correction.any() || is_intentional_spelling(input)) return {};
    Builder builder{input, dict, user, options, {}};
    const auto readings = correct_readings(input, options.correction);
    bool found_word = false;
    for (const auto &reading : readings) {
        found_word = builder.add_words(reading) || found_word;
        builder.add_leading_words(reading);
    }
    if (!found_word && !readings.empty()) builder.add_sentence(readings.front());
    return std::move(builder.out);
}

void yield_rare_abbreviations(std::vector<Candidate> &candidates, const std::string &input) {
    if (input.find_first_of("aeiouv") == std::string::npos) return;
    const Candidate *best = nullptr;
    for (const auto &candidate : candidates) {
        if (candidate.source != Source::Correction || !candidate.whole) continue;
        if (!best || candidate.score > best->score) best = &candidate;
    }
    if (!best) return;
    const double ceiling = best->score - kYieldStep;
    const int64_t common = best->weight;
    for (auto &candidate : candidates) {
        if (candidate.source != Source::Jianpin || candidate.score <= ceiling) continue;
        if (candidate.weight * kAbbreviationRarity >= common) continue;
        candidate.score = ceiling + kYieldedOrder * candidate.score;
    }
}

void mark_umlaut_spellings(std::vector<Candidate> &candidates, const std::string &input, const DecodeOptions &options) {
    if (!options.correction_marker || !(options.correction.transposition || options.correction.neighbor)) return;
    if (input.find("nue") == std::string::npos && input.find("lue") == std::string::npos) return;
    for (auto &candidate : candidates) {
        const bool spelled_with_v =
            candidate.key.find("nve") != std::string::npos || candidate.key.find("lve") != std::string::npos;
        if (candidate.whole && spelled_with_v) candidate.marked = true;
    }
}

} // namespace msime
