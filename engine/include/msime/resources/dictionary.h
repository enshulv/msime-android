#pragma once

#include <cstdint>
#include <string>
#include <string_view>
#include <unordered_map>
#include <vector>

namespace msime {

struct WordItem {
    std::string key;   // canonical pinyin key, syllables joined by '\''
    std::string jp;    // jianpin initials, e.g. "nh"
    std::string value; // UTF-8 candidate text
    int32_t weight = 0;
    int32_t learned = 0; // runtime frequency adjustment (never serialized)
    int32_t total_weight() const { return weight + learned; }
};

// Compact binary dictionary. File layout (little endian):
//   8 bytes  magic "MSIME_D1"
//   u32      version (1 = pinyin, 2 = english)
//   u32      entry count
//   repeated: u16 key_len, key, u16 jp_len, jp, u16 value_len, value, i32 weight
class Dictionary {
  public:
    bool load(const std::string &path);
    bool loaded() const { return loaded_; }
    uint64_t revision() const { return revision_; }
    size_t size() const { return items_.size(); }

    // Exact canonical key lookup ("ni'hao"), ordered by descending weight.
    const std::vector<const WordItem *> &lookup(const std::string &key) const;
    // Jianpin lookup ("nh"), ordered by descending weight.
    const std::vector<const WordItem *> &lookup_jp(const std::string &jp) const;
    // All words whose key starts with `key` plus a syllable boundary, i.e.
    // longer words beginning with the given complete key. Ordered by weight.
    std::vector<const WordItem *> lookup_prefix(const std::string &key, size_t limit = 24) const;
    // Words whose key starts with an arbitrary string prefix (partial syllable).
    std::vector<const WordItem *> lookup_raw_prefix(const std::string &prefix, size_t limit = 24) const;
    bool has_prefix(const std::string &prefix) const;
    std::vector<WordItem> lookup_text(const std::string &text) const;
    // Keys whose key is a single syllable equal to `syllable`.
    const std::vector<const WordItem *> &single_chars(const std::string &syllable) const { return lookup(syllable); }
    // Raw entry vector (used for English dictionary access).
    const std::vector<WordItem> &entries() const { return items_; }

    // Sum of weights for a single-character syllable, used by nine-key priors.
    int64_t syllable_weight(const std::string &syllable) const;

  private:
    bool loaded_ = false;
    bool english_ = false;
    uint64_t revision_ = 0;
    std::vector<WordItem> items_;
    std::unordered_map<std::string, std::vector<const WordItem *>> by_key_;
    std::unordered_map<std::string, std::vector<const WordItem *>> by_jp_;
    std::vector<std::string> sorted_keys_;
    std::unordered_map<std::string, int64_t> syllable_weight_;
    mutable std::unordered_multimap<std::string, const WordItem *> by_text_;
};

} // namespace msime
