#pragma once

#include <cstddef>
#include <cstdint>
#include <string>
#include <string_view>
#include <unordered_map>
#include <vector>

namespace msime {

struct EnglishWord {
    std::string text;
    int32_t weight = 0;
};

size_t edit_distance(std::string_view first, std::string_view second);

class EnglishCorrector {
  public:
    explicit EnglishCorrector(const std::vector<EnglishWord> &lexicon);
    std::vector<EnglishWord> correct(std::string_view typed) const;

  private:
    std::unordered_map<std::string, std::vector<EnglishWord>> by_sound_;
};

} // namespace msime
