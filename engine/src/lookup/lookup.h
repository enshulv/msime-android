#pragma once

#include "lookup/english_correction.h"
#include "msime/lookup/nine_key.h"
#include "msime/types/candidate_group.h"
#include "msime/types/conversion.h"
#include "msime/types/reading.h"
#include "query/query.h"

#include <memory>
#include <vector>

namespace msime {

class Lookup {
  public:
    std::vector<CandidateGroup> find(const Query &query, const Reading &reading);
    Conversion convert(const Query &query, const Reading &reading) const;
    std::vector<Candidate> correct_english(const Query &query);
    void complete(const Query &query, const Reading &reading, const Candidate *first,
                  std::vector<Candidate> &candidates) const;
    void reset() { nine_key_.reset(); }

  private:
    std::unique_ptr<NineKeyDecoder> nine_key_;
    std::unique_ptr<EnglishCorrector> corrector_;
    const Dictionary *corrected_from_ = nullptr;
    size_t corrected_size_ = 0;
};

} // namespace msime
