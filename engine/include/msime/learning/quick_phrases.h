#pragma once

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
    bool has_code_starting(const std::string &typed) const;
    void add(const std::string &code, const std::string &text);
    bool remove(const std::string &text);

  private:
    learning::UserJournal *journal_;
    std::vector<QuickPhrase> phrases_;
};

} // namespace msime
