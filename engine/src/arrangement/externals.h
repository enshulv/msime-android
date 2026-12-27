#pragma once

#include "arrangement/arrangement.h"
#include "arrangement/mixed.h"
#include "msime/resources/helpcode.h"
#include "msime/types/helpcode_split.h"

#include <cstdint>
#include <optional>
#include <string>
#include <vector>

namespace msime {
namespace arrangement {

void drop_unfit_externals(std::vector<Candidate> &candidates, const HelpcodeSplit &split, const HelpcodeTable *table);

class ExternalList {
  public:
    bool submit(uint64_t version, const External &incoming);
    bool withdraw(uint64_t version, const std::string &source);
    bool holds_rows(uint64_t version) const { return version == version_ && !items_.empty(); }
    void add_to(MixedSources &sources, uint64_t version, int consumed) const;
    void insert_into(std::vector<Candidate> &candidates, uint64_t version, int consumed) const;
    void promote_in(std::vector<Candidate> &candidates, uint64_t version) const;
    void add_sentence(uint64_t version, Candidate row);
    void reorder(uint64_t version, std::vector<std::string> texts);

  private:
    std::vector<External>::iterator find_source(const std::string &source);

    void settle_late_rows(std::vector<Candidate> &candidates, uint64_t version) const;

    std::vector<External> items_;
    uint64_t version_ = 0;
    std::vector<std::string> order_;
    uint64_t order_version_ = 0;
    std::optional<Candidate> sentence_;
    uint64_t sentence_version_ = 0;
};

} // namespace arrangement
} // namespace msime
