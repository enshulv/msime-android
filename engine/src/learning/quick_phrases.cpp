#include "msime/learning/quick_phrases.h"

#include "learning/user_journal.h"
#include "msime/utf8.h"

#include <algorithm>

namespace msime {

void QuickPhrases::reload() {
    phrases_.clear();
    if (!journal_) return;
    for (const auto &item : journal_->state().phrases())
        phrases_.push_back({item.second.code, item.second.text, item.second.weight});
}

bool QuickPhrases::has_code_starting(const std::string &typed) const {
    return std::any_of(phrases_.begin(), phrases_.end(),
                       [&](const QuickPhrase &phrase) { return phrase.code.compare(0, typed.size(), typed) == 0; });
}

void QuickPhrases::add(const std::string &code, const std::string &text) {
    const std::string lowered = to_lower_ascii(code);
    const bool known = std::any_of(phrases_.begin(), phrases_.end(), [&](const QuickPhrase &phrase) {
        return to_lower_ascii(phrase.code) == lowered && phrase.text == text;
    });
    if (!known) commit({learning::PhraseRecord{lowered, text, kDefaultWeight, 0}});
}

bool QuickPhrases::commit(const std::vector<learning::Record> &records, learning::UnsavedChange if_unsaved) {
    if (records.empty()) return true;
    if (!journal_) return false;
    const bool stored = journal_->commit(records, if_unsaved);
    reload();
    return stored;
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
        if (starts_with(to_lower_ascii(phrase.code), code) || starts_with(phrase.text, code)) {
            out.push_back({phrase.text, "快捷短语"});
            if (out.size() >= limit) break;
        }
    }
    return out;
}

} // namespace msime
