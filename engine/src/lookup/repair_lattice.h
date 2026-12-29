#pragma once

#include "lookup/slip_lattice.h"

#include <array>
#include <optional>
#include <string>
#include <unordered_map>
#include <vector>

namespace msime {

class RepairLattice {
  public:
    static constexpr int kRepairedKeys = 5;
    static constexpr int kBlindRepairedKeys = 3;
    static constexpr int kRewrittenLetters = 2;
    static constexpr size_t kLanes = (kRepairedKeys + 1) * (kRewrittenLetters + 1);

    std::vector<SlippedReading> follow(const std::string &letters, const std::vector<KeyLanding> *landings,
                                       const Dictionary &dict);

  private:
    struct Chain {
        size_t start = 0;
        std::string key;
        std::vector<int> offsets;
        int keys = 0;
        int rewritten = 0;
        double cost = 0;
        bool changed_last = false;
        int evidence = kAsLikelyAsTyped;

        bool changed() const { return keys + rewritten > 0; }
    };
    struct Step {
        double score = 0;
        size_t lane = 0;
        size_t end = 0;
        size_t chain = 0;
        size_t rank = 0;
    };
    struct Column {
        std::vector<Chain> chains;
        std::array<std::vector<Step>, kLanes> best;
    };

    void chain_up(size_t end, const Dictionary &dict);
    void extend_paths(size_t end, const Dictionary &dict);
    SlippedReading traced(Step step) const;
    std::vector<SlippedReading> offered() const;

    struct KnownKey {
        bool starts = false;
        std::optional<std::optional<double>> heaviest;
    };

    KnownKey &known(const std::string &key, const Dictionary &dict);
    std::optional<double> heaviest_word(const std::string &key, const Dictionary &dict);
    void prune(std::vector<Chain> &chains, const Dictionary &dict);

    const Dictionary *dict_ = nullptr;
    std::unordered_map<std::string, KnownKey> keys_;
    uint64_t revision_ = 0;
    std::string letters_;
    std::vector<KeyLanding> landings_;
    int most_keys_ = kBlindRepairedKeys;
    std::vector<Column> columns_;
};

} // namespace msime
