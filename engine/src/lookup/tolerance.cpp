#include "lookup/tolerance.h"

#include "lookup/correction.h"

#include <algorithm>

namespace msime {

namespace {

constexpr double kClearMargin = 2.0;
constexpr double kPenaltyPerGuess = 1.0;
constexpr double kRankStep = 0.001;
constexpr double kUnrankedScore = 20.0;
constexpr size_t kReadings = 6;
constexpr size_t kLongSyllables = 4;
constexpr int kLongMaxTypos = 8;
constexpr const char *kBadge = "〔Trigram〕";

bool typed_word(const Candidate &candidate) {
    return candidate.whole && candidate.source != Source::Sentence;
}

struct WholeScores {
    std::vector<double> ordered;

    explicit WholeScores(const std::vector<Candidate> &listed) {
        for (const auto &candidate : listed) {
            if (candidate.whole) ordered.push_back(candidate.score);
        }
        std::sort(ordered.rbegin(), ordered.rend());
    }

    double first() const { return ordered.empty() ? kUnrankedScore : ordered.front() + kRankStep; }

    double second() const {
        if (ordered.empty()) return kUnrankedScore;
        if (ordered.size() == 1) return ordered.front() - kRankStep;
        return (ordered[0] + ordered[1]) / 2;
    }

    double last() const { return ordered.empty() ? kUnrankedScore : ordered.back() - kRankStep; }
};

bool is_listed_whole(const std::vector<Candidate> &listed, const std::string &text) {
    return std::any_of(listed.begin(), listed.end(),
                       [&](const Candidate &candidate) { return candidate.whole && candidate.text == text; });
}

struct Guess {
    Candidate row;
    double score = 0;
};

void offer(std::optional<Guess> &best, Candidate row, double score) {
    if (!best || score > best->score) best = Guess{std::move(row), score};
}

} // namespace

std::optional<Candidate> likelier_correction(const std::string &input, const std::vector<Segments> &typed,
                                             const std::vector<Candidate> &listed, const Dictionary &dict,
                                             const UserDictionary &user, const DecodeOptions &options) {
    CorrectionRules rules = options.correction;
    rules.neighbor = false;
    if (!options.sentence_enabled || !options.model || !rules.any()) return std::nullopt;
    if (input.find('\'') != std::string::npos) return std::nullopt;
    const auto readings = correct_readings(input, rules, kReadings);
    if (readings.empty()) return std::nullopt;

    SentenceSearch search(dict, user, options);
    std::optional<double> as_typed;
    for (const auto &syllables : typed) {
        const auto sentence = search.most_likely(syllables);
        if (!sentence) continue;
        as_typed = as_typed ? std::max(*as_typed, sentence->score) : sentence->score;
    }
    if (!as_typed) return std::nullopt;

    std::optional<Guess> best;
    for (const auto &reading : readings) {
        const auto sentence = search.most_likely(reading.syllables);
        if (!sentence) continue;
        const double gain = sentence->score - *as_typed - kClearMargin * reading.errors;
        if (gain <= 0) continue;
        offer(best, corrected_candidate(input, reading, sentence->text, sentence->key, options), gain);
    }
    if (search.timed_out() || !best || is_listed_whole(listed, best->row.text)) return std::nullopt;
    const WholeScores scores(listed);
    const bool has_typed_word = std::any_of(listed.begin(), listed.end(), typed_word);
    best->row.score = has_typed_word ? scores.second() : scores.first();
    return std::move(best->row);
}

std::optional<Candidate> tolerated_sentence(const std::string &input, const std::vector<Abbreviation> &abbreviations,
                                            const std::vector<Candidate> &listed, const Dictionary &dict,
                                            const UserDictionary &user, const DecodeOptions &options) {
    if (!options.sentence_enabled || !options.model || !options.correction.any()) return std::nullopt;
    if (is_intentional_spelling(input) || !correct_readings(input, options.correction, 1).empty()) return std::nullopt;

    const auto readings = correct_readings(input, options.correction, kReadings, kLongMaxTypos);
    SentenceSearch search(dict, user, options);
    std::optional<Guess> best;
    for (const auto &reading : readings) {
        if (reading.syllables.size() <= kLongSyllables) continue;
        const auto sentence = search.most_likely(reading.syllables);
        if (!sentence) continue;
        offer(best, corrected_candidate(input, reading, sentence->text, sentence->key, options),
              sentence->score - kPenaltyPerGuess * reading.errors);
    }
    for (const auto &abbreviation : abbreviations) {
        if (abbreviation.length <= kLongSyllables) continue;
        const auto sentence = search.most_likely(abbreviation.length, abbreviation.words);
        if (!sentence) continue;
        Candidate row{sentence->text,
                      sentence->key,
                      Source::Sentence,
                      options.sentence_badge ? kBadge : "",
                      0.0,
                      static_cast<int>(input.size()),
                      true,
                      0,
                      false};
        offer(best, std::move(row), sentence->score - kPenaltyPerGuess * static_cast<double>(abbreviation.abbreviated));
    }
    if (search.timed_out() || !best || is_listed_whole(listed, best->row.text)) return std::nullopt;
    best->row.score = WholeScores(listed).last();
    return std::move(best->row);
}

} // namespace msime
