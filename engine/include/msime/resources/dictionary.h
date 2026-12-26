#pragma once

#include "msime/resources/packed_dictionary.h"

#include <cstddef>
#include <cstdint>
#include <string>
#include <unordered_map>
#include <vector>

namespace msime {

struct WordItem {
    std::string key;   // canonical pinyin key, syllables joined by '\''
    std::string value; // UTF-8 candidate text
    int32_t weight = 0;
    int32_t learned = 0; // runtime frequency adjustment (never serialized)
    int32_t total_weight() const { return weight + learned; }
};

class Dictionary {
  public:
    enum class Contents { Chinese, English };

    bool load(const std::string &path, Contents contents = Contents::Chinese);
    bool loaded() const { return packed_.is_open(); }
    uint64_t revision() const { return revision_; }
    size_t size() const { return packed_.size(); }

    // Exact canonical key lookup ("ni'hao"), ordered by descending weight.
    const std::vector<const WordItem *> &lookup(const std::string &key) const;
    // Jianpin lookup ("nh"), ordered by descending weight.
    const std::vector<const WordItem *> &lookup_jp(const std::string &jp) const;
    // All words whose key starts with `key` plus a syllable boundary, i.e.
    // longer words beginning with the given complete key. Ordered by weight.
    std::vector<const WordItem *> lookup_prefix(const std::string &key, size_t limit = 24) const;
    // Words whose key starts with an arbitrary string prefix (partial syllable).
    std::vector<const WordItem *> lookup_raw_prefix(const std::string &prefix, size_t limit = 24) const;
    bool has_prefix(const std::string &prefix) const { return packed_.has_prefix(prefix); }
    std::vector<WordItem> lookup_text(const std::string &text) const;
    // Keys whose key is a single syllable equal to `syllable`.
    const std::vector<const WordItem *> &single_chars(const std::string &syllable) const { return lookup(syllable); }
    // Raw entry vector (used for English dictionary access).
    const std::vector<WordItem> &entries() const;

    // Sum of weights for a single-character syllable, used by nine-key priors.
    int64_t syllable_weight(const std::string &syllable) const;

  private:
    struct Words {
        std::vector<WordItem> items;
        std::vector<const WordItem *> view;
    };

    std::vector<const WordItem *> heaviest_under(const std::string &prefix, size_t per_code, size_t scan_limit,
                                                 size_t limit) const;

    resources::PackedDictionary packed_;
    Contents contents_ = Contents::Chinese;
    uint64_t revision_ = 0;
    mutable std::unordered_map<std::string, Words> by_key_;
    mutable std::unordered_map<std::string, Words> by_jp_;
    mutable std::vector<WordItem> entries_;
    mutable std::unordered_map<std::string, int64_t> syllable_weight_;
};

} // namespace msime
