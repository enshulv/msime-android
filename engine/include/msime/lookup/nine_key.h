#pragma once

#include "msime/lookup/lattice.h"
#include "msime/resources/grid.h"
#include "msime/types/candidate_group.h"

#include <string>
#include <unordered_map>
#include <vector>

namespace msime {

// Decodes a digit/group-code string into unranked candidate groups.
class NineKeyDecoder {
  public:
    explicit NineKeyDecoder(KeyGrid grid);

    // `digits` contains grid codes (digits for NineKey, group letters for
    // 14/18-key). `options.max_candidates` caps the result.
    std::vector<CandidateGroup> decode(const std::string &digits, const Dictionary &dict, const UserDictionary &user,
                                       const DecodeOptions &options) const;

    // Possible complete-syllable spellings covering the start of `digits`,
    // used for the left column of the nine-key keyboard.
    std::vector<std::string> spellings_for(const std::string &digits, size_t limit = 16) const;

    KeyGrid grid() const { return grid_; }

  private:
    KeyGrid grid_;
    SpellingTable table_;
    std::unordered_map<std::string, std::vector<std::string>> syllables_by_code_;
    size_t max_code_length_ = 0;
};

} // namespace msime
