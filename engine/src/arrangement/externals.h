#pragma once

#include "arrangement/arrangement.h"

#include <cstdint>
#include <functional>
#include <string>
#include <vector>

namespace msime {
namespace arrangement {

class ExternalList {
  public:
    bool submit(uint64_t version, const External &incoming);
    void insert_into(std::vector<Candidate> &candidates, uint64_t version, int consumed,
                     const std::function<std::string(const std::string &)> &convert) const;

  private:
    std::vector<External> items_;
    uint64_t version_ = 0;
};

} // namespace arrangement
} // namespace msime
