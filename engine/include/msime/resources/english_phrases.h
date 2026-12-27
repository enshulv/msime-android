#pragma once

#include "msime/resources/packed_dictionary.h"

#include <cstddef>
#include <string>
#include <string_view>
#include <vector>

namespace msime {

struct EnglishPhrase {
    std::string text;
    std::string letters;
};

class EnglishPhrases {
  public:
    bool load(const std::string &path);
    std::vector<EnglishPhrase> matching(std::string_view letters, size_t limit) const;
    std::string gloss(std::string_view phrase) const;
    const resources::PackedDictionary &table() const { return table_; }

  private:
    resources::PackedDictionary table_;
};

} // namespace msime
