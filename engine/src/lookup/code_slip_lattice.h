#pragma once

#include "msime/lookup/lattice.h"
#include "msime/resources/grid.h"
#include "msime/syllables.h"
#include "msime/types/code_book.h"

#include <array>
#include <memory>
#include <string>
#include <vector>

namespace msime {

struct CodeKey {
    char code = 0;
    char precise = 0;
    char only = 0;
    bool cut_before = false;
    KeyLanding landing;

    bool strayable() const { return !precise && !only; }
};

struct CodeSlipReading {
    Segments syllables;
    double cost = 0;
    double weight = 0;
    int slips = 0;
};

std::shared_ptr<const CodeBook> grid_code_book(KeyGrid grid);

class CodeSlipLattice {
  public:
    static constexpr int kMostSlips = 2;

    bool strays(const CodeKey &key) const;
    void follow(const std::vector<CodeKey> &keys, std::shared_ptr<const CodeBook> book, const Dictionary &dict);
    std::vector<CodeSlipReading> ending_at(size_t length, int slips) const;
    bool starts_a_syllable(const std::vector<CodeKey> &keys, size_t from) const;

  private:
    struct Piece {
        std::string syllable;
        size_t keys = 0;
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

    std::vector<Piece> pieces_ending_at(size_t end) const;
    void extend(size_t end, const Dictionary &dict);
    CodeSlipReading traced(Step step, int slips) const;

    std::shared_ptr<const CodeBook> book_;
    const Dictionary *dict_ = nullptr;
    uint64_t revision_ = 0;
    std::vector<CodeKey> keys_;
    std::vector<Column> columns_;
};

} // namespace msime
