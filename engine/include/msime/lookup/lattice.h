#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/lookup/autocorrect.h"
#include "msime/resources/dictionary.h"
#include "msime/types/candidate.h"
#include "msime/types/key_landing.h"
#include "msime/types/reading.h"

#include <chrono>
#include <cstdint>
#include <functional>
#include <optional>
#include <string>
#include <unordered_set>
#include <vector>

namespace msime {

class LanguageModel;
class SentenceSearch;
class SlipLattice;
class RepairLattice;

using SentenceClock = std::chrono::steady_clock::time_point (*)();

struct DecodeOptions {
    uint32_t fuzzy_rules = 0;
    bool jianpin_enabled = true;
    bool sentence_enabled = true;
    CorrectionRules correction;
    bool correction_marker = true;
    bool allow_partial = true;
    bool compose = true;
    size_t max_candidates = 80;
    bool exhaustive = false;
    std::function<bool(const std::string &, size_t)> accepts;
    const LanguageModel *model = nullptr;
    bool sentence_show_next = false;
    bool sentence_badge = false;
    double sentence_bonus = 2.0;
    size_t sentence_alternatives = 0;
    SentenceClock clock = &std::chrono::steady_clock::now;
    size_t sentence_work_limit = 4000;
    SentenceSearch *sentences = nullptr;
    const std::vector<KeyLanding> *landings = nullptr;
    SlipLattice *slips = nullptr;
    RepairLattice *repairs = nullptr;
    const std::unordered_set<std::string> *kept_as_typed = nullptr;
};

struct PartialTail {
    std::string typed;
    std::string spelled;
};

std::vector<Candidate> decode_spelled(const std::vector<SpelledKeys> &spelled,
                                      const std::vector<std::string> &zero_initials, const Dictionary &dict,
                                      const DecodeOptions &options);

std::vector<Candidate> decode_quanpin(const std::string &input, const Dictionary &dict, const DecodeOptions &options);

std::vector<Candidate> decode_readings(const std::vector<std::vector<std::string>> &readings,
                                       const PartialTail &partial, int units_per_syllable, const Dictionary &dict,
                                       const DecodeOptions &options);

std::optional<Candidate> decode_sentence(const std::vector<std::string> &syllables, const Dictionary &dict);

} // namespace msime
