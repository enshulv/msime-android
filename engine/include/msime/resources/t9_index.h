#pragma once

#include "msime/resources/dictionary.h"

#include <string>
#include <vector>

namespace msime {

class T9Index {
  public:
    // The heaviest words whose letters type as `digits` on the nine-key pad, or start that way.
    std::vector<const WordItem *> matches(const Dictionary &english, const std::string &digits, size_t limit) const;
};

} // namespace msime
