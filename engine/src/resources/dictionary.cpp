#include "msime/resources/dictionary.h"

#include <algorithm>
#include <limits>

namespace msime {

namespace {

constexpr size_t kEvery = static_cast<size_t>(-1);
constexpr size_t kRawPrefixPerKey = 3;
constexpr size_t kRawPrefixScan = 4000;

WordItem to_word(resources::PackedEntry &&entry) {
    constexpr int64_t kHeaviest = std::numeric_limits<int32_t>::max();
    return {std::move(entry.code), std::move(entry.text), static_cast<int32_t>(std::min(entry.weight, kHeaviest))};
}

template <class Cache, class Read>
const std::vector<const WordItem *> &remembered(Cache &cache, const std::string &key, Read read) {
    const auto found = cache.find(key);
    if (found != cache.end()) return found->second.view;
    auto &words = cache[key];
    auto entries = read();
    words.items.reserve(entries.size());
    for (auto &entry : entries) words.items.push_back(to_word(std::move(entry)));
    words.view.reserve(words.items.size());
    for (const auto &item : words.items) words.view.push_back(&item);
    return words.view;
}

} // namespace

bool Dictionary::load(const std::string &path, Contents contents) {
    ++revision_;
    contents_ = contents;
    by_key_.clear();
    by_jp_.clear();
    entries_.clear();
    syllable_weight_.clear();
    return packed_.open(path) == resources::OpenResult::kOk;
}

const std::vector<const WordItem *> &Dictionary::lookup(const std::string &key) const {
    return remembered(by_key_, key, [&] { return packed_.lookup(key, kEvery); });
}

const std::vector<const WordItem *> &Dictionary::lookup_jp(const std::string &jp) const {
    return remembered(by_jp_, jp, [&] { return packed_.lookup_alias(jp, kEvery); });
}

std::vector<const WordItem *> Dictionary::heaviest_under(const std::string &prefix, size_t per_code, size_t scan_limit,
                                                         size_t limit) const {
    struct Hit {
        resources::PackedEntry entry;
        size_t position;
    };
    std::vector<Hit> hits;
    packed_.visit_codes(prefix, per_code, [&](std::vector<resources::PackedEntry> &&entries) {
        for (size_t i = 0; i < entries.size() && hits.size() < scan_limit; ++i) {
            hits.push_back({std::move(entries[i]), i});
        }
        return hits.size() < scan_limit;
    });
    std::sort(hits.begin(), hits.end(), [](const Hit &a, const Hit &b) {
        if (a.entry.weight != b.entry.weight) return a.entry.weight > b.entry.weight;
        return a.entry.text < b.entry.text;
    });
    if (hits.size() > limit) hits.resize(limit);
    std::vector<const WordItem *> result;
    result.reserve(hits.size());
    for (const auto &hit : hits) {
        const auto &words = lookup(hit.entry.code);
        if (hit.position < words.size()) result.push_back(words[hit.position]);
    }
    return result;
}

std::vector<const WordItem *> Dictionary::lookup_prefix(const std::string &key, size_t limit) const {
    if (key.empty()) return {};
    return heaviest_under(key + "'", limit, limit, limit);
}

std::vector<const WordItem *> Dictionary::lookup_raw_prefix(const std::string &prefix, size_t limit) const {
    if (prefix.empty()) return {};
    if (contents_ == Contents::English) return heaviest_under(prefix, kEvery, kEvery, limit);
    return heaviest_under(prefix, kRawPrefixPerKey, kRawPrefixScan, limit);
}

std::vector<WordItem> Dictionary::lookup_text(const std::string &text) const {
    std::vector<WordItem> words;
    for (auto &entry : packed_.lookup_text(text, kEvery)) words.push_back(to_word(std::move(entry)));
    return words;
}

const std::vector<WordItem> &Dictionary::entries() const {
    if (entries_.empty()) {
        entries_.reserve(packed_.size());
        packed_.visit_codes("", kEvery, [&](std::vector<resources::PackedEntry> &&entries) {
            for (auto &entry : entries) entries_.push_back(to_word(std::move(entry)));
            return true;
        });
    }
    return entries_;
}

int64_t Dictionary::syllable_weight(const std::string &syllable) const {
    if (syllable.find('\'') != std::string::npos) return 0;
    const auto found = syllable_weight_.find(syllable);
    if (found != syllable_weight_.end()) return found->second;
    int64_t total = 0;
    for (const auto *item : lookup(syllable)) total += item->weight;
    syllable_weight_.emplace(syllable, total);
    return total;
}

} // namespace msime
