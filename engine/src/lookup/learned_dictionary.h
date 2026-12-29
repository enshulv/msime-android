#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/resources/dictionary.h"

#include <deque>
#include <unordered_map>

namespace msime {

// A dictionary as the user has changed it: deletions removed, user words merged, effective weights.
class LearnedDictionary : public Dictionary {
  public:
    const Dictionary &bind(const Dictionary &base, const UserDictionary *user, DictionaryKind kind);

    bool loaded() const override { return base_->loaded(); }
    bool withdrawn(const std::string &key, const std::string &text) const override {
        return user_->deleted(kind_, key, text);
    }
    uint64_t revision() const override { return base_->revision(); }
    uint64_t contents() const override { return (base_->contents() << 32) + user_revision_; }
    const std::vector<const WordItem *> &lookup(const std::string &key) const override;
    const std::vector<const WordItem *> &lookup_jp(const std::string &jp) const override;
    const std::vector<const WordItem *> &heaviest_jp(const std::string &jp) const override;
    std::vector<const WordItem *> lookup_prefix(const std::string &key, size_t limit) const override;
    std::vector<const WordItem *> lookup_raw_prefix(const std::string &prefix, size_t limit) const override;
    bool has_prefix(const std::string &prefix) const override;
    int64_t syllable_weight(const std::string &syllable) const override { return base_->syllable_weight(syllable); }

  private:
    using Cache = std::unordered_map<std::string, std::vector<const WordItem *>>;

    const std::vector<const WordItem *> &cached(Cache &cache, const std::string &key,
                                                const std::vector<const WordItem *> &base,
                                                const std::vector<const learning::SeedWord *> &seeds,
                                                const std::vector<const UserWord *> &words) const;
    std::vector<const WordItem *> with_seeds(const std::vector<const WordItem *> &shipped,
                                             const std::vector<const learning::SeedWord *> &seeds) const;
    std::vector<const WordItem *> merge(const std::vector<const WordItem *> &base,
                                        const std::vector<const UserWord *> &words) const;
    std::vector<const WordItem *> merge_prefix(const std::string &prefix, size_t limit,
                                               std::vector<const WordItem *> (Dictionary::*find)(const std::string &,
                                                                                                 size_t) const,
                                               const std::string &wanted) const;

    const Dictionary *base_ = nullptr;
    const UserDictionary *user_ = nullptr;
    DictionaryKind kind_ = DictionaryKind::Pinyin;
    uint64_t user_revision_ = 0;
    uint64_t base_revision_ = 0;
    mutable Cache by_key_;
    mutable Cache by_jp_;
    mutable Cache by_prefix_;
    mutable std::deque<WordItem> items_;
};

} // namespace msime
