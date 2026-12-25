#include "msime/learning/quick_phrases.h"

#include "msime/utf8.h"

#include <algorithm>

namespace msime {

void QuickPhrases::add(const std::string &code, const std::string &text) {
    for (auto &phrase : phrases_) {
        if (phrase.text == text) {
            phrase.code = code;
            return;
        }
    }
    phrases_.push_back({code, text});
}

bool QuickPhrases::remove(const std::string &text) {
    size_t before = phrases_.size();
    phrases_.erase(
        std::remove_if(phrases_.begin(), phrases_.end(), [&](const QuickPhrase &p) { return p.text == text; }),
        phrases_.end());
    return phrases_.size() != before;
}

std::vector<LocalCandidate> QuickPhrases::query(const std::string &code, size_t limit) const {
    std::vector<LocalCandidate> out;
    if (code.empty()) return out;
    for (const auto &phrase : phrases_) {
        if (starts_with(phrase.code, code) || starts_with(phrase.text, code)) {
            out.push_back({phrase.text, "快捷短语"});
            if (out.size() >= limit) break;
        }
    }
    return out;
}

} // namespace msime
