#include "msime/resources/dictionary.h"

#include <algorithm>
#include <limits>

namespace msime {

namespace {

constexpr size_t kEveryMatch = static_cast<size_t>(-1);
constexpr size_t kHeaviestMatches = 64;

int32_t clamped(int64_t weight) {
    return static_cast<int32_t>(std::min<int64_t>(weight, std::numeric_limits<int32_t>::max()));
}

std::string initials(const std::string &key) {
    std::string out;
    bool boundary = true;
    for (char ch : key) {
        if (boundary && ch != '\'') out.push_back(ch);
        boundary = ch == '\'' || ch == ' ';
    }
    return out;
}

WordItem word_of(resources::PackedEntry &entry) {
    WordItem word;
    word.jp = initials(entry.code);
    word.key = std::move(entry.code);
    word.value = std::move(entry.text);
    word.weight = clamped(entry.weight);
    return word;
}

bool lowercase_letters(std::string_view code) {
    return std::all_of(code.begin(), code.end(), [](char ch) { return ch >= 'a' && ch <= 'z'; });
}

} // namespace

bool Dictionary::load(const std::string &path) {
    name_ = path.substr(path.find_last_of("/\\") + 1);
    ++revision_;
    ++contents_;
    items_.clear();
    by_key_.clear();
    by_jp_.clear();
    by_jp_heaviest_.clear();
    by_prefix_.clear();
    by_letters_.clear();
    initial_items_.clear();
    by_initial_.clear();
    syllable_weights_.clear();
    return packed_.open(path) == resources::OpenResult::kOk;
}

size_t Dictionary::remembered() const {
    return items_.size() + by_key_.size() + by_jp_.size() + by_jp_heaviest_.size() + by_prefix_.size() +
           by_letters_.size();
}

void Dictionary::trim() const {
    if (remembered() <= kRememberedWords) return;
    ++revision_;
    by_key_.clear();
    by_jp_.clear();
    by_jp_heaviest_.clear();
    by_prefix_.clear();
    by_letters_.clear();
    items_.clear();
}

std::vector<const WordItem *> Dictionary::keep(std::vector<resources::PackedEntry> entries,
                                               std::deque<WordItem> &items) {
    std::vector<const WordItem *> out;
    out.reserve(entries.size());
    for (auto &entry : entries) {
        items.push_back(word_of(entry));
        out.push_back(&items.back());
    }
    return out;
}

const std::vector<const WordItem *> &Dictionary::lookup(const std::string &key) const {
    const auto found = by_key_.find(key);
    if (found != by_key_.end()) return found->second;
    return by_key_.emplace(key, keep(packed_.lookup(key, kEveryMatch), items_)).first->second;
}

const std::vector<const WordItem *> &Dictionary::lookup_jp(const std::string &jp) const {
    const auto found = by_jp_.find(jp);
    if (found != by_jp_.end()) return found->second;
    return by_jp_.emplace(jp, keep(packed_.lookup_alias(jp, kEveryMatch), items_)).first->second;
}

const std::vector<const WordItem *> &Dictionary::heaviest_jp(const std::string &jp) const {
    const auto every = by_jp_.find(jp);
    if (every != by_jp_.end()) return every->second;
    const auto found = by_jp_heaviest_.find(jp);
    if (found != by_jp_heaviest_.end()) return found->second;
    return by_jp_heaviest_.emplace(jp, keep(packed_.lookup_alias(jp, kHeaviestMatches), items_)).first->second;
}

std::vector<const WordItem *> Dictionary::lookup_prefix(const std::string &key, size_t limit) const {
    if (key.empty()) return {};
    return lookup_raw_prefix(key + "'", limit);
}

std::vector<const WordItem *> Dictionary::lookup_raw_prefix(const std::string &prefix, size_t limit) const {
    if (prefix.empty()) return {};
    const bool whole_initial = prefix.size() == 1 && limit == packed_.size();
    Cache &cache = whole_initial ? by_initial_ : by_prefix_;
    const std::string slot = std::to_string(limit) + ':' + prefix;
    const auto found = cache.find(slot);
    if (found != cache.end()) return found->second;
    auto words = keep(packed_.lookup_prefix(prefix, limit), whole_initial ? initial_items_ : items_);
    return cache.emplace(slot, std::move(words)).first->second;
}

std::vector<const WordItem *> Dictionary::lookup_letters(const std::string &prefix, size_t limit) const {
    if (prefix.empty()) return {};
    const std::string slot = std::to_string(limit) + ':' + prefix;
    const auto found = by_letters_.find(slot);
    if (found != by_letters_.end()) return found->second;
    return by_letters_.emplace(slot, keep(packed_.lookup_prefix(prefix, limit, lowercase_letters), items_))
        .first->second;
}

std::vector<WordItem> Dictionary::lookup_text(const std::string &text) const {
    std::vector<WordItem> words;
    for (auto &entry : packed_.lookup_text(text, kEveryMatch)) words.push_back(word_of(entry));
    return words;
}

std::vector<WordItem> Dictionary::words_with_prefix(const std::string &prefix) const {
    std::vector<WordItem> words;
    for (auto &entry : packed_.lookup_prefix(prefix, kEveryMatch)) words.push_back(word_of(entry));
    return words;
}

int64_t Dictionary::syllable_weight(const std::string &syllable) const {
    if (syllable.find('\'') != std::string::npos) return 0;
    const auto found = syllable_weights_.find(syllable);
    if (found != syllable_weights_.end()) return found->second;
    int64_t total = 0;
    for (const auto &entry : packed_.lookup(syllable, kEveryMatch)) total += entry.weight;
    if (total != 0) syllable_weights_.emplace(syllable, total);
    return total;
}

} // namespace msime
