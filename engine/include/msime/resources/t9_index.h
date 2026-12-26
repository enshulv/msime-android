#pragma once

#include "msime/resources/dictionary.h"
#include "msime/resources/grid.h"

#include <string>
#include <utility>
#include <vector>

namespace msime {

class T9Index {
  public:
    std::vector<const WordItem *> matches(const Dictionary &english, KeyGrid grid, const GridInput &input,
                                          size_t limit);
    int32_t common_weight(const Dictionary &english);
    void reset() { weighed_ = nullptr; }

  private:
    const Dictionary *weighed_ = nullptr;
    uint64_t revision_ = 0;
    int32_t common_weight_ = 1;
};

} // namespace msime
