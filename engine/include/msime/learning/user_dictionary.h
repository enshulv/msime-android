#pragma once

#include <cstdint>
#include <string>
#include <unordered_map>
#include <vector>

namespace msime {

struct UserWord {
    std::string key;   // canonical pinyin key, e.g. "ni'hao"
    std::string jp;    // initials
    std::string value; // UTF-8 text
    int32_t weight = 1;
    int64_t last_used = 0;
};

// Personal dictionary with frequency learning. Persisted as a UTF-8 text file:
//   key \t value \t weight
class UserDictionary {
  public:
    bool load(const std::string &path);
    bool save();
    bool save_deferred();
    bool sync();
    void set_path(const std::string &path) { path_ = path; }

    // Learn a committed word. `key` may be empty (unknown reading -> stored
    // under a literal key so it can still be surfaced by the exact input).
    bool add(const std::string &key, const std::string &value, int32_t increment = 1);
    void remove(const std::string &key, const std::string &value);
    bool remove_by_value(const std::string &value);
    // Pins a word to the top of its reading's candidate list (large weight).
    bool pin(const std::string &key, const std::string &value);
    // Weight at or above this value is treated as pinned by the UI.
    static constexpr int32_t kPinnedWeight = 10000000;
    void clear();
    bool empty() const { return words_.empty(); }
    size_t size() const { return words_.size(); }

    const std::vector<const UserWord *> &lookup(const std::string &key) const;
    const std::vector<const UserWord *> &lookup_jp(const std::string &jp) const;
    // All words whose key starts with `prefix` (partial syllable included).
    std::vector<const UserWord *> lookup_prefix(const std::string &prefix, size_t limit = 24) const;
    const std::vector<UserWord> &all() const { return words_; }
    int32_t weight_of(const std::string &key, const std::string &value) const;

  private:
    void rebuild_index();
    std::string serialized() const;

    std::string path_;
    bool unsynced_ = false;
    std::vector<UserWord> words_;
    std::unordered_map<std::string, std::vector<const UserWord *>> by_key_;
    std::unordered_map<std::string, std::vector<const UserWord *>> by_jp_;
};

} // namespace msime
