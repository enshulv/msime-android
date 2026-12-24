#pragma once

#include "msime/types/local.h"

#include <cstddef>
#include <string>
#include <vector>

namespace msime {

struct QuickPhrase {
    std::string code; // pinyin jianpin / trigger code, e.g. "nh"
    std::string text; // phrase text
};

class QuickPhrases {
  public:
    void set_phrases(std::vector<QuickPhrase> phrases) { phrases_ = std::move(phrases); }
    const std::vector<QuickPhrase> &phrases() const { return phrases_; }
    // Match by trigger code prefix (e.g. "nh" -> "你好，很高兴认识你").
    std::vector<LocalCandidate> query(const std::string &code, size_t limit = 8) const;
    void add(const std::string &code, const std::string &text);
    bool remove(const std::string &text);

  private:
    std::vector<QuickPhrase> phrases_;
};

} // namespace msime
