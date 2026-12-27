#pragma once

#include "msime/types/dictionary_kind.h"

#include <cstddef>
#include <cstdint>
#include <memory>
#include <optional>
#include <string>
#include <string_view>
#include <utility>
#include <vector>

namespace msime {
namespace learning {

struct SeedWord {
    DictionaryKind kind = DictionaryKind::Pinyin;
    std::string key;
    std::string text;
    int32_t weight = 0;
    bool whole_only = false;
    std::string jp;
};

std::string encode_seed_words(const std::vector<SeedWord> &words);
std::vector<SeedWord> decode_seed_words(std::string_view content);

using SeedMarks = std::vector<uint64_t>;
uint64_t seed_mark(DictionaryKind kind, const std::string &key, const std::string &text);
std::string encode_seed_marks(const std::vector<SeedWord> &words);
std::optional<SeedMarks> decode_seed_marks(std::string_view content);

class SeedBlock {
  public:
    explicit SeedBlock(std::vector<SeedWord> words);

    const std::vector<SeedWord> &words() const { return words_; }
    bool contains(DictionaryKind kind, const std::string &key, const std::string &text) const;
    std::optional<size_t> index_of(DictionaryKind kind, const std::string &key, const std::string &text) const;
    void at_key(DictionaryKind kind, const std::string &key, std::vector<const SeedWord *> &out) const;
    void at_jp(DictionaryKind kind, const std::string &jp, std::vector<const SeedWord *> &out) const;
    void with_prefix(DictionaryKind kind, const std::string &prefix, std::vector<const SeedWord *> &out) const;
    bool has_prefix(DictionaryKind kind, const std::string &prefix) const;

  private:
    std::vector<SeedWord> words_;
    std::vector<const SeedWord *> by_jp_;
};

class SeedShelf {
  public:
    void put(const std::string &id, std::shared_ptr<const SeedBlock> block, bool on);
    void switch_to(const std::string &id, bool on);
    void remove(const std::string &id);
    void clear();
    std::shared_ptr<const SeedBlock> block(const std::string &id) const;

    std::vector<const SeedWord *> at_key(DictionaryKind kind, const std::string &key) const;
    std::vector<const SeedWord *> at_jp(DictionaryKind kind, const std::string &jp) const;
    std::vector<const SeedWord *> with_prefix(DictionaryKind kind, const std::string &prefix, size_t limit) const;
    const std::vector<const SeedWord *> &letter_words() const { return letter_words_; }
    bool has_prefix(DictionaryKind kind, const std::string &prefix) const;
    bool contains(DictionaryKind kind, const std::string &key, const std::string &text) const;

  private:
    struct Shelved {
        std::string id;
        std::shared_ptr<const SeedBlock> block;
        bool on = false;
    };

    void restock();
    size_t sources_on() const;

    std::vector<Shelved> shelved_;
    std::vector<const SeedWord *> letter_words_;
};

} // namespace learning
} // namespace msime
