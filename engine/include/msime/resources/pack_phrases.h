#pragma once

#include <string>
#include <string_view>
#include <vector>

namespace msime {

struct PackPhrase {
    std::string code;
    std::string text;
    int position = 0;
};

class PackPhrases {
  public:
    void replace(std::string_view lines);
    const std::vector<PackPhrase> &rows() const { return rows_; }

  private:
    std::vector<PackPhrase> rows_;
};

} // namespace msime
