#include "msime/learning/user_dictionary.h"

#include "learning/user_journal.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <limits>

namespace msime {

namespace {

bool heavier(const UserWord *a, const UserWord *b) {
    if (a->weight != b->weight) return a->weight > b->weight;
    return a->value < b->value;
}

std::string id_of(const std::string &key, const std::string &value) {
    return std::to_string(key.size()) + ':' + key + value;
}

std::string initials_of(const std::string &key) {
    std::string initials;
    for (const auto &segment : split_key(key)) {
        if (!segment.empty()) initials.push_back(segment[0]);
    }
    return initials;
}

void place(std::vector<const UserWord *> &bucket, const UserWord *word) {
    bucket.insert(std::upper_bound(bucket.begin(), bucket.end(), word, heavier), word);
}

void take(std::vector<const UserWord *> &bucket, const UserWord *word) {
    bucket.erase(std::remove(bucket.begin(), bucket.end(), word), bucket.end());
}

} // namespace

void UserDictionary::reload() {
    words_.clear();
    by_id_.clear();
    by_key_.clear();
    by_jp_.clear();
    if (!journal_) return;
    for (const auto &item : journal_->state().entries()) {
        const learning::EntryRecord &entry = item.second;
        if (entry.id.kind != learning::DictionaryKind::Pinyin) continue;
        const auto weight =
            static_cast<int32_t>(std::clamp<int64_t>(entry.weight, 1, std::numeric_limits<int32_t>::max()));
        auto word =
            std::make_unique<UserWord>(UserWord{entry.id.key, initials_of(entry.id.key), entry.id.text, weight});
        by_id_.emplace(id_of(word->key, word->value), word.get());
        by_key_[word->key].push_back(word.get());
        if (!word->jp.empty()) by_jp_[word->jp].push_back(word.get());
        words_.push_back(std::move(word));
    }
    for (auto &bucket : by_key_) std::sort(bucket.second.begin(), bucket.second.end(), heavier);
    for (auto &bucket : by_jp_) std::sort(bucket.second.begin(), bucket.second.end(), heavier);
}

bool UserDictionary::save() const {
    if (!journal_) return false;
    journal_->flush_soon();
    return true;
}

UserWord *UserDictionary::find(const std::string &key, const std::string &value) const {
    const auto found = by_id_.find(id_of(key, value));
    return found == by_id_.end() ? nullptr : found->second;
}

UserWord *UserDictionary::insert(const std::string &key, const std::string &value, int32_t weight) {
    words_.push_back(std::make_unique<UserWord>(UserWord{key, initials_of(key), value, weight}));
    UserWord *word = words_.back().get();
    by_id_.emplace(id_of(key, value), word);
    place(by_key_[word->key], word);
    if (!word->jp.empty()) place(by_jp_[word->jp], word);
    return word;
}

void UserDictionary::assign(const std::string &key, const std::string &value, int32_t weight) {
    UserWord *word = find(key, value);
    if (!word) {
        word = insert(key, value, weight);
    } else {
        take(by_key_[word->key], word);
        if (!word->jp.empty()) take(by_jp_[word->jp], word);
        word->weight = weight;
        place(by_key_[word->key], word);
        if (!word->jp.empty()) place(by_jp_[word->jp], word);
    }
    if (journal_) journal_->commit({entry_of(*word)});
}

learning::Record UserDictionary::entry_of(const UserWord &word) const {
    return learning::EntryRecord{
        {learning::DictionaryKind::Pinyin, word.key, word.value}, word.weight, 0, learning::Origin::Added, 0};
}

void UserDictionary::forget(const UserWord *word) {
    take(by_key_[word->key], word);
    if (!word->jp.empty()) take(by_jp_[word->jp], word);
    by_id_.erase(id_of(word->key, word->value));
}

bool UserDictionary::add(const std::string &key, const std::string &value, int32_t increment) {
    if (value.empty() || !is_plain_text(key) || !is_plain_text(value)) return false;
    const UserWord *word = find(key, value);
    assign(key, value, word ? word->weight + increment : std::max(1, increment));
    return true;
}

bool UserDictionary::pin(const std::string &key, const std::string &value) {
    if (value.empty() || !is_plain_text(key) || !is_plain_text(value)) return false;
    assign(key, value, kPinnedWeight);
    return true;
}

bool UserDictionary::remove_by_value(const std::string &value) {
    std::vector<learning::Record> removals;
    for (const auto &word : words_) {
        if (word->value != value) continue;
        forget(word.get());
        removals.emplace_back(learning::RemoveRecord{{learning::DictionaryKind::Pinyin, word->key, word->value}});
    }
    if (removals.empty()) return false;
    words_.erase(std::remove_if(words_.begin(), words_.end(), [&](const auto &word) { return word->value == value; }),
                 words_.end());
    if (journal_) journal_->commit(removals);
    return true;
}

const std::vector<const UserWord *> &UserDictionary::lookup(const std::string &key) const {
    static const std::vector<const UserWord *> empty;
    auto found = by_key_.find(key);
    return found == by_key_.end() ? empty : found->second;
}

const std::vector<const UserWord *> &UserDictionary::lookup_jp(const std::string &jp) const {
    static const std::vector<const UserWord *> empty;
    auto found = by_jp_.find(jp);
    return found == by_jp_.end() ? empty : found->second;
}

std::vector<const UserWord *> UserDictionary::lookup_prefix(const std::string &prefix, size_t limit) const {
    std::vector<const UserWord *> result;
    for (const auto &word : words_) {
        if (starts_with(word->key, prefix)) result.push_back(word.get());
    }
    std::sort(result.begin(), result.end(), heavier);
    if (result.size() > limit) result.resize(limit);
    return result;
}

int32_t UserDictionary::weight_of(const std::string &key, const std::string &value) const {
    const UserWord *word = find(key, value);
    return word ? word->weight : 0;
}

} // namespace msime
