#pragma once

#include "arrangement/arrangement.h"
#include "arrangement/mixed.h"

#include <cstdint>
#include <string>
#include <vector>

namespace msime {
namespace arrangement {

class ExternalList {
  public:
    bool submit(uint64_t version, const External &incoming);
    bool withdraw(uint64_t version, const std::string &source);
    void add_to(MixedSources &sources, uint64_t version, int consumed) const;
    void insert_into(std::vector<Candidate> &candidates, uint64_t version, int consumed) const;

  private:
    std::vector<External>::iterator find_source(const std::string &source);

    std::vector<External> items_;
    uint64_t version_ = 0;
};

} // namespace arrangement
} // namespace msime
