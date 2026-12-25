#pragma once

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
    void reset() { nine_key_.reset(); }

  private:
    std::unique_ptr<NineKeyDecoder> nine_key_;
};

} // namespace msime
