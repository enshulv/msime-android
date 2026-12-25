#pragma once

#include "msime/resources/dictionary.h"

#include <string>
#include <utility>
#include <vector>

namespace msime {

class T9Index {
  public:
    using Entry = std::pair<std::string, const WordItem *>;

    const std::vector<Entry> &entries(const Dictionary &english);
    void reset() { indexed_ = nullptr; }

  private:
    const Dictionary *indexed_ = nullptr;
    uint64_t revision_ = 0;
    std::vector<Entry> by_code_;
};

} // namespace msime
