#pragma once

#include "msime/lookup/lattice.h"
#include "msime/syllables.h"

#include <array>
#include <optional>
#include <string>
#include <vector>

namespace msime {

struct SlippedReading {
    LooseCut cut;
    Segments syllables;
    std::vector<int> offsets;
    double cost = 0;
    double weight = 0;
    bool tail_slipped = false;
    int evidence = kAsLikelyAsTyped;
    int edits = 0;
    bool repaired = false;
};

class SlipLattice {
    static constexpr int kMostEdits = 2;
    static constexpr size_t kLanes = 2 * (kMostEdits + 1);

  public:
    void follow(const std::string &letters, const std::vector<KeyLanding> *landings, const Dictionary &dict);
    std::optional<double> as_typed(size_t length) const;
    std::vector<SlippedReading> slipped() const;
    std::vector<SlippedReading> edited() const;
    bool by_touch() const { return by_touch_; }

  private:
    struct Chain {
        size_t start = 0;
        std::string key;
        std::vector<int> offsets;
        int slips = 0;
        double cost = 0;
        bool slipped_last = false;
        int evidence = kAsLikelyAsTyped;
        int edits = 0;
    };
    struct Step {
        double score = 0;
        int lane = 0;
        size_t end = 0;
        size_t chain = 0;
        size_t rank = 0;
    };
    struct Column {
        std::vector<Chain> chains;
        std::array<std::vector<Step>, kLanes> best;
    };

    void extend(size_t end, const Dictionary &dict);
    SlippedReading traced(Step step) const;

    const Dictionary *dict_ = nullptr;
    uint64_t revision_ = 0;
    bool by_touch_ = false;
    std::string letters_;
    std::vector<KeyLanding> landings_;
    std::vector<Column> columns_;
};

} // namespace msime
