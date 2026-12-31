#pragma once

#include "msime/lookup/lattice.h"
#include "msime/resources/grid.h"
#include "msime/syllables.h"

#include <array>
#include <optional>
#include <string>
#include <unordered_map>
#include <vector>

namespace msime {

struct GridKey {
    char code = 0;
    char precise = 0;
    char only = 0;
    bool cut_before = false;
    KeyLanding landing;

    bool strayable() const { return !precise && !only; }
};

struct GridSlipReading {
    Segments syllables;
    double cost = 0;
    double weight = 0;
    int slips = 0;
};

class GridSlipLattice {
  public:
    static constexpr int kMostSlips = 2;

    bool strays(const GridKey &key) const;
    void follow(const std::vector<GridKey> &keys, KeyGrid grid, const Dictionary &dict);
    std::vector<GridSlipReading> ending_at(size_t length, int slips) const;
    bool starts_a_syllable(const std::vector<GridKey> &keys, size_t from) const;

  private:
    struct Piece {
        std::string syllable;
        int slips = 0;
        double cost = 0;
    };
    struct Chain {
        size_t start = 0;
        std::string key;
        int slips = 0;
        double cost = 0;
    };
    struct Step {
        double score = 0;
        double cost = 0;
        size_t end = 0;
        size_t chain = 0;
        int before = 0;
        size_t rank = 0;
    };
    struct Column {
        std::vector<Chain> chains;
        std::array<std::vector<Step>, kMostSlips + 1> best;
    };

    void respell(KeyGrid grid);
    std::vector<Piece> pieces_ending_at(size_t end) const;
    void extend(size_t end, const Dictionary &dict);
    GridSlipReading traced(Step step, int slips) const;

    std::unordered_map<std::string, std::vector<std::string>> syllables_;
    std::optional<KeyGrid> spelled_grid_;
    KeyGrid grid_ = KeyGrid::NineKey;
    const Dictionary *dict_ = nullptr;
    uint64_t revision_ = 0;
    std::vector<GridKey> keys_;
    std::vector<Column> columns_;
};

} // namespace msime
