#pragma once

#include "msime/learning/records.h"

#include <cstddef>
#include <cstdint>
#include <memory>
#include <string>
#include <unordered_map>
#include <vector>

namespace msime {

namespace learning {
class UserJournal;
}

struct UserWord {
    std::string key;   // canonical pinyin key, e.g. "ni'hao"
    std::string jp;    // initials
    std::string value; // UTF-8 text
    int32_t weight = 1;
};

class UserDictionary {
  public:
    explicit UserDictionary(learning::UserJournal *journal = nullptr) : journal_(journal) {}

    void reload();
    bool save() const;

    // Learn a committed word. `key` may be empty (unknown reading -> stored
    // under a literal key so it can still be surfaced by the exact input).
    bool add(const std::string &key, const std::string &value, int32_t increment = 1);
    bool remove_by_value(const std::string &value);
    // Pins a word to the top of its reading's candidate list (large weight).
    bool pin(const std::string &key, const std::string &value);
    // Weight at or above this value is treated as pinned by the UI.
    static constexpr int32_t kPinnedWeight = 10000000;
    bool empty() const { return words_.empty(); }
    size_t size() const { return words_.size(); }
    const UserWord &at(size_t index) const { return *words_[index]; }

    const std::vector<const UserWord *> &lookup(const std::string &key) const;
    const std::vector<const UserWord *> &lookup_jp(const std::string &jp) const;
    // All words whose key starts with `prefix` (partial syllable included).
    std::vector<const UserWord *> lookup_prefix(const std::string &prefix, size_t limit = 24) const;
    int32_t weight_of(const std::string &key, const std::string &value) const;

  private:
    using Index = std::unordered_map<std::string, std::vector<const UserWord *>>;

    UserWord *find(const std::string &key, const std::string &value) const;
    UserWord *insert(const std::string &key, const std::string &value, int32_t weight);
    void assign(const std::string &key, const std::string &value, int32_t weight);
    void forget(const UserWord *word);
    learning::Record entry_of(const UserWord &word) const;

    learning::UserJournal *journal_;
    std::vector<std::unique_ptr<UserWord>> words_;
    std::unordered_map<std::string, UserWord *> by_id_;
    Index by_key_;
    Index by_jp_;
};

} // namespace msime
