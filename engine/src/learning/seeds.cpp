#include "msime/learning/seeds.h"

#include "learning/line_format.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cstring>
#include <tuple>

namespace msime {
namespace learning {

namespace {

constexpr size_t kSeedFields = 5;

std::string initials_of(const std::string &key) {
    std::string initials;
    for (const auto &segment : split_key(key)) {
        if (!segment.empty()) initials.push_back(segment[0]);
    }
    return initials;
}

auto reading_of(const SeedWord &word) {
    return std::tie(word.kind, word.key, word.text);
}

auto initials_of_word(const SeedWord &word) {
    return std::tie(word.kind, word.jp);
}

bool before(const SeedWord &a, const SeedWord &b) {
    return reading_of(a) < reading_of(b);
}

bool heavier(const SeedWord *a, const SeedWord *b) {
    if (a->weight != b->weight) return a->weight > b->weight;
    return std::tie(a->text, a->key) < std::tie(b->text, b->key);
}

void keep_heaviest_of_each(std::vector<const SeedWord *> &words) {
    std::sort(words.begin(), words.end(), [](const SeedWord *a, const SeedWord *b) {
        if (reading_of(*a) != reading_of(*b)) return before(*a, *b);
        return a->weight > b->weight;
    });
    words.erase(std::unique(words.begin(), words.end(),
                            [](const SeedWord *a, const SeedWord *b) { return reading_of(*a) == reading_of(*b); }),
                words.end());
}

std::vector<const SeedWord *> ranked(std::vector<const SeedWord *> words, size_t limit, size_t sources) {
    if (sources > 1) keep_heaviest_of_each(words);
    const size_t kept = std::min(limit, words.size());
    std::partial_sort(words.begin(), words.begin() + static_cast<std::ptrdiff_t>(kept), words.end(), heavier);
    words.resize(kept);
    return words;
}

std::vector<SeedWord>::const_iterator first_at(const std::vector<SeedWord> &words, DictionaryKind kind,
                                               const std::string &key) {
    return std::lower_bound(words.begin(), words.end(), std::tie(kind, key),
                            [](const SeedWord &word, const auto &at) { return std::tie(word.kind, word.key) < at; });
}

} // namespace

std::string encode_seed_words(const std::vector<SeedWord> &words) {
    std::string out;
    for (const SeedWord &word : words) {
        out += checksummed(join_fields(
            {kind_name(word.kind), word.key, word.text, std::to_string(word.weight), word.whole_only ? "1" : "0"}));
    }
    return out;
}

std::vector<SeedWord> decode_seed_words(std::string_view content) {
    std::vector<SeedWord> words;
    for (const std::string_view line : split_on(content, '\n')) {
        const auto body = verified(line);
        if (!body) continue;
        auto fields = split_fields(*body);
        if (!fields || fields->size() != kSeedFields) continue;
        const auto kind = kind_named((*fields)[0]);
        const auto weight = parse_number((*fields)[3]);
        if (!kind || !weight) continue;
        words.push_back({*kind,
                         std::move((*fields)[1]),
                         std::move((*fields)[2]),
                         static_cast<int32_t>(*weight),
                         (*fields)[4] == "1",
                         {}});
    }
    return words;
}

namespace {

class Fnv1a {
  public:
    void take(char byte) { hash_ = (hash_ ^ static_cast<unsigned char>(byte)) * 1099511628211ull; }
    void take(std::string_view bytes) {
        for (const char byte : bytes) take(byte);
    }
    uint64_t hash() const { return hash_; }

  private:
    uint64_t hash_ = 14695981039346656037ull;
};

uint64_t checksum_of(std::string_view bytes) {
    Fnv1a fnv;
    fnv.take(bytes);
    return fnv.hash();
}

} // namespace

uint64_t seed_mark(DictionaryKind kind, const std::string &key, const std::string &text) {
    Fnv1a fnv;
    fnv.take(static_cast<char>(kind));
    fnv.take(key);
    fnv.take('\t');
    fnv.take(text);
    return fnv.hash();
}

std::string encode_seed_marks(const std::vector<SeedWord> &words) {
    SeedMarks marks;
    marks.reserve(words.size());
    for (const SeedWord &word : words) marks.push_back(seed_mark(word.kind, word.key, word.text));
    std::sort(marks.begin(), marks.end());
    std::string content(reinterpret_cast<const char *>(marks.data()), marks.size() * sizeof(uint64_t));
    const uint64_t checksum = checksum_of(content);
    content.append(reinterpret_cast<const char *>(&checksum), sizeof(checksum));
    return content;
}

std::optional<SeedMarks> decode_seed_marks(std::string_view content) {
    if (content.size() < sizeof(uint64_t) || content.size() % sizeof(uint64_t) != 0) return std::nullopt;
    const std::string_view listed = content.substr(0, content.size() - sizeof(uint64_t));
    uint64_t checksum = 0;
    std::memcpy(&checksum, content.data() + listed.size(), sizeof(checksum));
    if (checksum != checksum_of(listed)) return std::nullopt;
    SeedMarks marks(listed.size() / sizeof(uint64_t));
    std::memcpy(marks.data(), listed.data(), listed.size());
    return marks;
}

SeedBlock::SeedBlock(std::vector<SeedWord> words) : words_(std::move(words)) {
    std::sort(words_.begin(), words_.end(), before);
    by_jp_.reserve(words_.size());
    for (SeedWord &word : words_) {
        word.jp = initials_of(word.key);
        by_jp_.push_back(&word);
    }
    std::stable_sort(by_jp_.begin(), by_jp_.end(),
                     [](const SeedWord *a, const SeedWord *b) { return initials_of_word(*a) < initials_of_word(*b); });
}

bool SeedBlock::contains(DictionaryKind kind, const std::string &key, const std::string &text) const {
    return index_of(kind, key, text).has_value();
}

std::optional<size_t> SeedBlock::index_of(DictionaryKind kind, const std::string &key, const std::string &text) const {
    const auto wanted = std::tie(kind, key, text);
    const auto found = std::lower_bound(words_.begin(), words_.end(), wanted,
                                        [](const SeedWord &word, const auto &at) { return reading_of(word) < at; });
    if (found == words_.end() || reading_of(*found) != wanted) return std::nullopt;
    return static_cast<size_t>(found - words_.begin());
}

void SeedBlock::at_key(DictionaryKind kind, const std::string &key, std::vector<const SeedWord *> &out) const {
    for (auto it = first_at(words_, kind, key); it != words_.end() && it->kind == kind && it->key == key; ++it) {
        out.push_back(&*it);
    }
}

void SeedBlock::at_jp(DictionaryKind kind, const std::string &jp, std::vector<const SeedWord *> &out) const {
    auto it = std::lower_bound(by_jp_.begin(), by_jp_.end(), std::tie(kind, jp),
                               [](const SeedWord *word, const auto &at) { return initials_of_word(*word) < at; });
    for (; it != by_jp_.end() && (*it)->kind == kind && (*it)->jp == jp; ++it) out.push_back(*it);
}

void SeedBlock::with_prefix(DictionaryKind kind, const std::string &prefix, std::vector<const SeedWord *> &out) const {
    for (auto it = first_at(words_, kind, prefix);
         it != words_.end() && it->kind == kind && starts_with(it->key, prefix); ++it) {
        out.push_back(&*it);
    }
}

bool SeedBlock::has_prefix(DictionaryKind kind, const std::string &prefix) const {
    const auto found = first_at(words_, kind, prefix);
    return found != words_.end() && found->kind == kind && starts_with(found->key, prefix);
}

void SeedShelf::put(const std::string &id, std::shared_ptr<const SeedBlock> block, bool on) {
    const auto found =
        std::find_if(shelved_.begin(), shelved_.end(), [&](const Shelved &each) { return each.id == id; });
    if (found == shelved_.end()) {
        shelved_.push_back({id, std::move(block), on});
    } else {
        *found = {id, std::move(block), on};
    }
    restock();
}

void SeedShelf::switch_to(const std::string &id, bool on) {
    for (Shelved &each : shelved_) {
        if (each.id == id) each.on = on;
    }
    restock();
}

void SeedShelf::remove(const std::string &id) {
    shelved_.erase(std::remove_if(shelved_.begin(), shelved_.end(), [&](const Shelved &each) { return each.id == id; }),
                   shelved_.end());
    restock();
}

void SeedShelf::clear() {
    shelved_.clear();
    restock();
}

std::shared_ptr<const SeedBlock> SeedShelf::block(const std::string &id) const {
    for (const Shelved &each : shelved_) {
        if (each.id == id) return each.block;
    }
    return nullptr;
}

size_t SeedShelf::sources_on() const {
    return static_cast<size_t>(
        std::count_if(shelved_.begin(), shelved_.end(), [](const Shelved &each) { return each.on; }));
}

void SeedShelf::restock() {
    letter_words_.clear();
    for (const Shelved &each : shelved_) {
        if (each.on) each.block->with_prefix(DictionaryKind::Latin, "", letter_words_);
    }
    if (sources_on() > 1) keep_heaviest_of_each(letter_words_);
}

std::vector<const SeedWord *> SeedShelf::at_key(DictionaryKind kind, const std::string &key) const {
    std::vector<const SeedWord *> out;
    for (const Shelved &each : shelved_) {
        if (each.on) each.block->at_key(kind, key, out);
    }
    return ranked(std::move(out), static_cast<size_t>(-1), sources_on());
}

std::vector<const SeedWord *> SeedShelf::at_jp(DictionaryKind kind, const std::string &jp) const {
    std::vector<const SeedWord *> out;
    for (const Shelved &each : shelved_) {
        if (each.on) each.block->at_jp(kind, jp, out);
    }
    return ranked(std::move(out), static_cast<size_t>(-1), sources_on());
}

std::vector<const SeedWord *> SeedShelf::with_prefix(DictionaryKind kind, const std::string &prefix,
                                                     size_t limit) const {
    std::vector<const SeedWord *> out;
    for (const Shelved &each : shelved_) {
        if (each.on) each.block->with_prefix(kind, prefix, out);
    }
    return ranked(std::move(out), limit, sources_on());
}

bool SeedShelf::has_prefix(DictionaryKind kind, const std::string &prefix) const {
    return std::any_of(shelved_.begin(), shelved_.end(),
                       [&](const Shelved &each) { return each.on && each.block->has_prefix(kind, prefix); });
}

bool SeedShelf::contains(DictionaryKind kind, const std::string &key, const std::string &text) const {
    return std::any_of(shelved_.begin(), shelved_.end(),
                       [&](const Shelved &each) { return each.on && each.block->contains(kind, key, text); });
}

} // namespace learning
} // namespace msime
