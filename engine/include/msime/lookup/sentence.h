#pragma once

#include "msime/lookup/latin_path.h"
#include "msime/lookup/lattice.h"
#include "msime/syllables.h"
#include "msime/types/ranked_sentence.h"

#include <functional>
#include <memory>
#include <optional>
#include <string>
#include <vector>

namespace msime {

inline constexpr const char *kSentenceBadge = "〔Trigram〕";

struct SpanWord {
    std::string text;
    std::string key;
    double weight = 0;
};

using SpanWords = std::function<std::vector<SpanWord>(size_t first, size_t count)>;

struct LikelySentence {
    std::string text;
    std::string key;
    double score = 0;
};

class SentenceSearch {
  public:
    SentenceSearch(const Dictionary &dict, const DecodeOptions &options);
    ~SentenceSearch();

    void add(const Segments &syllables, int raw_length, const std::vector<SentenceWord> &extra = {});
    std::vector<Candidate> settle(const std::function<bool(const std::string &)> &listed) const;
    std::optional<LikelySentence> most_likely(const Segments &syllables);
    std::optional<LikelySentence> most_likely(size_t length, const SpanWords &words);
    std::optional<LikelySentence> compose(size_t length, const SpanWords &words);
    bool timed_out() const;
    std::vector<RankedSentence> ranked(size_t limit) const;

  private:
    struct Impl;
    std::unique_ptr<Impl> impl_;
};

} // namespace msime
