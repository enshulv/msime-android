#pragma once

#include "lookup/code_slip_lattice.h"
#include "lookup/english_correction.h"
#include "lookup/learned_dictionary.h"
#include "lookup/repair_lattice.h"
#include "lookup/slip_lattice.h"
#include "msime/lookup/latin_path.h"
#include "msime/lookup/nine_key.h"
#include "msime/types/candidate_group.h"
#include "msime/types/composition_reading.h"
#include "msime/types/conversion.h"
#include "msime/types/reading.h"
#include "query/query.h"

#include <functional>
#include <memory>
#include <optional>
#include <string>
#include <unordered_map>
#include <vector>

namespace msime {

struct LookupFilter {
    std::function<bool(const std::string &, size_t)> accepts;
    bool exhaustive = false;
};

class Lookup {
  public:
    const Dictionary &pinyin_words(const Query &query);
    std::vector<CandidateGroup> find(const Query &query, const Reading &reading, const LookupFilter *filter = nullptr);
    std::optional<Candidate> mended_pairs(const Query &query, std::shared_ptr<const CodeBook> book,
                                          const std::vector<Candidate> &found, const std::vector<SpelledKeys> &spelled);
    SentenceChoices sentence_choices(const Query &query, const Reading &reading);
    std::optional<Candidate> latin_sentence(const Query &query, const LatinPath &path);
    Conversion convert(const Query &query, const Reading &reading) const;
    std::vector<Candidate> correct_english(const Query &query);
    void complete(const Query &query, const Reading &reading, const Candidate *first,
                  std::vector<Candidate> &candidates) const;
    using Segment = std::function<std::vector<GridPath>(const std::string &codes, const std::string &precise)>;
    struct GridFound {
        std::vector<GridRow> rows;
        SentenceChoices sentences;
    };
    GridFound find_grid(const Query &query, const GridReading &reading, const Segment &segment);

  private:
    using Readings = std::vector<std::vector<std::string>>;

    void mend_grid(const Query &query, const GridReading &reading, std::vector<GridRow> &rows);
    SentenceChoices grid_sentence_choices(const Query &query, const GridReading &reading);
    Readings readings_after(const Query &query, const GridReading &reading, size_t keys, const Segment &segment);

    std::unordered_map<std::string, Readings> retained_;
    KeyGrid retained_grid_ = KeyGrid::NineKey;
    std::unique_ptr<EnglishCorrector> corrector_;
    const Dictionary *corrected_from_ = nullptr;
    size_t corrected_size_ = 0;
    SlipLattice slips_;
    RepairLattice repairs_;
    CodeSlipLattice code_slips_;
    CodeSlipLattice pair_slips_;
    mutable LearnedDictionary pinyin_;
    mutable LearnedDictionary wubi_;
    mutable LearnedDictionary zhuyin_;
};

} // namespace msime
