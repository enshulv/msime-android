#pragma once

#include "msime/lookup/lattice.h"
#include "msime/lookup/sentence.h"
#include "msime/syllables.h"

#include <optional>
#include <string>
#include <vector>

namespace msime {

struct Token {
    std::string text;
    bool initial = false; // true: only the initial part was typed
    std::string letters = {};
};

struct Tokenization {
    std::vector<Token> tokens;
    std::vector<int> offsets;
};

bool word_matches_tokens(const std::string &key, const Tokenization &t);
std::vector<SpanWord> words_for_tokens(const Dictionary &dict, const Tokenization &tokens);

struct LeadingSpan {
    std::vector<const WordItem *> items;
    std::string key;
    Source source = Source::Quanpin;
    int consumed = 0;
};

std::vector<LeadingSpan> leading_spans(const LooseCut &cut, const Dictionary &dict, bool abbreviations);
std::optional<LikelySentence> likely_reading(const LooseCut &cut, const Dictionary &dict, SentenceSearch &search);
std::optional<Candidate> composed_sentence(const std::vector<LooseCut> &cuts, const Dictionary &dict,
                                           const DecodeOptions &options);
void lift_completion(std::vector<Candidate> &out, const std::string &input, const std::vector<Segments> &typed,
                     const Dictionary &dict, const DecodeOptions &options);
std::string annotation_for_key(const std::string &key);
inline constexpr long long kCompletionLeads = 64;
inline constexpr long long kCompletionFollows = 2;
inline constexpr int kCommonCompletion = 10000;

const WordItem *heaviest_completion(const WordItem *best, Segments head, const std::string &tail,
                                    const Dictionary &dict);
std::optional<Candidate> leading_phrase(const Candidate &sentence, const LooseCut &cut, const Dictionary &dict);
bool recognises_any(const LooseCut &cut);
bool abbreviates_inside(const LooseCut &cut);

} // namespace msime
