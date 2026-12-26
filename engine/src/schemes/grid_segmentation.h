#pragma once

#include "msime/resources/dictionary.h"
#include "msime/resources/grid.h"
#include "msime/types/grid_reading.h"

#include <string>
#include <vector>

namespace msime {

struct GridConstraints {
    GridInput input;
    std::vector<size_t> cuts;
    std::vector<std::string> locked;
    char initial = 0;
};

class GridSegmenter {
  public:
    explicit GridSegmenter(KeyGrid grid) : table_(grid) {}

    KeyGrid grid() const { return table_.grid(); }
    std::vector<GridPath> paths(const GridConstraints &constraints, const Dictionary &dictionary) const;
    std::vector<std::string> heads(const GridConstraints &constraints) const;
    std::vector<std::string> readings(const GridConstraints &constraints, size_t from,
                                      const Dictionary &dictionary) const;
    std::vector<std::string> initials(const GridConstraints &constraints, size_t at) const;
    std::vector<std::string> spell(const GridConstraints &constraints, size_t from, const Dictionary &dictionary) const;

  private:
    bool fits(const GridConstraints &constraints, size_t from, const std::string &piece) const;

    SpellingTable table_;
};

} // namespace msime
