#include "msime/learning/quick_phrases.h"

#include "learning/user_journal.h"
#include "msime/utf8.h"

#include <algorithm>

namespace msime {

void QuickPhrases::reload() {
    phrases_.clear();
    if (!journal_) return;
    for (const auto &item : journal_->state().phrases()) phrases_.push_back({item.second.code, item.second.text});
}

void QuickPhrases::add(const std::string &code, const std::string &text) {
    std::vector<learning::Record> records;
    const auto found =
        std::find_if(phrases_.begin(), phrases_.end(), [&](const QuickPhrase &phrase) { return phrase.text == text; });
    if (found == phrases_.end()) {
        phrases_.push_back({code, text});
    } else {
        if (found->code == code) return;
        records.emplace_back(learning::PhraseRemoveRecord{found->code, text, 0});
        found->code = code;
    }
    records.emplace_back(learning::PhraseRecord{code, text, kDefaultWeight, 0});
    if (journal_) journal_->commit(records);
}

bool QuickPhrases::remove(const std::string &text) {
    std::vector<learning::Record> records;
    for (const QuickPhrase &phrase : phrases_) {
        if (phrase.text == text) records.emplace_back(learning::PhraseRemoveRecord{phrase.code, text, 0});
    }
    if (records.empty()) return false;
    phrases_.erase(
        std::remove_if(phrases_.begin(), phrases_.end(), [&](const QuickPhrase &p) { return p.text == text; }),
        phrases_.end());
    if (journal_) journal_->commit(records);
    return true;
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
