#include "learning/personal_counts.h"

#include "msime/utf8.h"

#include <algorithm>
#include <set>

namespace msime {
namespace learning {

namespace {

void trim(UserDictionary &user, size_t limit) {
    if (user.personal_size() <= limit) return;
    std::vector<PersonalRecord> records = user.personal_records();
    const size_t wanted = limit - limit / 4;
    size_t kept = records.size();
    int halvings = 0;
    while (kept > wanted) {
        ++halvings;
        kept = static_cast<size_t>(std::count_if(records.begin(), records.end(), [&](const PersonalRecord &record) {
            return (record.count >> halvings) > 0;
        }));
    }
    std::vector<Record> changes;
    changes.reserve(records.size());
    for (PersonalRecord &record : records) {
        record.count >>= halvings;
        changes.emplace_back(std::move(record));
    }
    user.commit(changes);
}

} // namespace

bool counts_as_personal(const std::string &text) {
    const std::u32string characters = utf8_to_utf32(text);
    return characters.size() >= 2 &&
           std::all_of(characters.begin(), characters.end(), [](char32_t cp) { return is_han(cp); });
}

void count_personal(const LearningPermit &, UserDictionary &user, const std::vector<PickedWord> &words, int64_t amount,
                    size_t limit) {
    std::set<std::string> seen;
    std::vector<Record> records;
    for (const PickedWord &word : words) {
        if (!counts_as_personal(word.text) || !seen.insert(word.text).second) continue;
        records.emplace_back(PersonalRecord{word.key, word.text, user.personal_count(word.key, word.text) + amount});
    }
    user.commit(records);
    trim(user, limit);
}

} // namespace learning
} // namespace msime
