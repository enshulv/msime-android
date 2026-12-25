#pragma once

#include "msime/types/local.h"

#include <cstddef>
#include <string>
#include <vector>

namespace msime {

namespace learning {
class UserJournal;
}

struct QuickPhrase {
    std::string code; // pinyin jianpin / trigger code, e.g. "nh"
    std::string text; // phrase text
};

class QuickPhrases {
  public:
    static constexpr int kDefaultWeight = 10;

    explicit QuickPhrases(learning::UserJournal *journal = nullptr) : journal_(journal) {}

    void reload();
    const std::vector<QuickPhrase> &phrases() const { return phrases_; }
    // Match by trigger code prefix (e.g. "nh" -> "你好，很高兴认识你").
    std::vector<LocalCandidate> query(const std::string &code, size_t limit = 8) const;
    void add(const std::string &code, const std::string &text);
    bool remove(const std::string &text);

  private:
    learning::UserJournal *journal_;
    std::vector<QuickPhrase> phrases_;
};

} // namespace msime
