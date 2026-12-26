#pragma once

#include <cstddef>
#include <deque>
#include <functional>
#include <string>
#include <vector>

namespace msime {
namespace neural {

class RerankCache {
  public:
    static constexpr size_t kCapacity = 32;

    std::vector<float> scores(const std::string &context, const std::vector<std::string> &candidates,
                              const std::function<std::vector<float>()> &compute);

  private:
    struct Entry {
        std::string context;
        std::vector<std::string> candidates;
        std::vector<float> scores;
    };

    std::deque<Entry> entries_;
};

} // namespace neural
} // namespace msime
