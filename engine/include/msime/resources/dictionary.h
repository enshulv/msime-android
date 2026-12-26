#pragma once

#include "msime/resources/packed_dictionary.h"

#include <cstddef>
#include <cstdint>
#include <functional>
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
    using WordVisitor = std::function<void(const std::string &text, int32_t weight)>;

    static constexpr size_t kRememberedWords = 10000;

    bool load(const std::string &path, Contents contents = Contents::Chinese);
    bool loaded() const { return packed_.is_open(); }
    uint64_t revision() const { return revision_; }
    size_t size() const { return packed_.size(); }
    size_t remembered() const { return remembered_; }
    void trim() const;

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
    // The heaviest words whose key starts with `prefix` and is all lower-case letters.
    std::vector<const WordItem *> lookup_letters(const std::string &prefix, size_t limit) const;
    void each_word(const std::string &prefix, const WordVisitor &visit) const;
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

    using Cache = std::unordered_map<std::string, Words>;

    struct Scan {
        size_t per_code = static_cast<size_t>(-1);
        size_t last_code_from = static_cast<size_t>(-1);
        size_t at_most = static_cast<size_t>(-1);
        bool letters_only = false;
    };

    std::vector<resources::PackedEntry> heaviest_under(const std::string &prefix, const Scan &scan, size_t limit) const;
    template <class Read>
    const std::vector<const WordItem *> &remember(Cache &cache, const std::string &key, Read read) const;

    resources::PackedDictionary packed_;
    Contents contents_ = Contents::Chinese;
    mutable uint64_t revision_ = 0;
    mutable size_t remembered_ = 0;
    mutable Cache by_key_;
    mutable Cache by_jp_;
    mutable Cache by_prefix_;
    mutable Cache by_initial_;
    mutable std::vector<WordItem> entries_;
    mutable std::unordered_map<std::string, int64_t> syllable_weight_;
};

} // namespace msime
