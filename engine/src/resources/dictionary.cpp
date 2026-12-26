#include "msime/resources/dictionary.h"

#include <algorithm>
#include <limits>

namespace msime {

namespace {

constexpr size_t kEvery = static_cast<size_t>(-1);
constexpr size_t kRawPrefixPerKey = 3;
constexpr size_t kRawPrefixScan = 4000;

int32_t clamped(int64_t weight) {
    return static_cast<int32_t>(std::min<int64_t>(weight, std::numeric_limits<int32_t>::max()));
}

WordItem to_word(resources::PackedEntry &&entry) {
    return {std::move(entry.code), std::move(entry.text), clamped(entry.weight)};
}

bool lowercase_letters(std::string_view code) {
    return std::all_of(code.begin(), code.end(), [](char ch) { return ch >= 'a' && ch <= 'z'; });
}

} // namespace

bool Dictionary::load(const std::string &path, Contents contents) {
    ++revision_;
    contents_ = contents;
    remembered_ = 0;
    by_key_.clear();
    by_jp_.clear();
    by_prefix_.clear();
    by_initial_.clear();
    entries_.clear();
    syllable_weight_.clear();
    return packed_.open(path) == resources::OpenResult::kOk;
}

void Dictionary::trim() const {
    if (remembered_ <= kRememberedWords) return;
    ++revision_;
    remembered_ = 0;
    by_key_.clear();
    by_jp_.clear();
    by_prefix_.clear();
}

template <class Read>
const std::vector<const WordItem *> &Dictionary::remember(Cache &cache, const std::string &key, Read read) const {
    const auto found = cache.find(key);
    if (found != cache.end()) return found->second.view;
    auto entries = read();
    auto &words = cache[key];
    words.items.reserve(entries.size());
    for (auto &entry : entries) words.items.push_back(to_word(std::move(entry)));
    words.view.reserve(words.items.size());
    for (const auto &item : words.items) words.view.push_back(&item);
    if (&cache != &by_initial_) remembered_ += 1 + words.items.size();
    return words.view;
}

const std::vector<const WordItem *> &Dictionary::lookup(const std::string &key) const {
    return remember(by_key_, key, [&] { return packed_.lookup(key, kEvery); });
}

const std::vector<const WordItem *> &Dictionary::lookup_jp(const std::string &jp) const {
    return remember(by_jp_, jp, [&] { return packed_.lookup_alias(jp, kEvery); });
}

std::vector<resources::PackedEntry> Dictionary::heaviest_under(const std::string &prefix, const Scan &scan,
                                                               size_t limit) const {
    struct Hit {
        int64_t weight;
        size_t index;
        size_t code;
    };
    std::vector<Hit> hits;
    std::vector<std::string> codes;
    packed_.visit_codes(prefix, [&](const resources::CodeRun &run) {
        if (hits.size() >= std::min(scan.last_code_from, scan.at_most) ||
            (scan.letters_only && !lowercase_letters(run.code))) {
            return;
        }
        const size_t taken = std::min({run.count, scan.per_code, scan.at_most - hits.size()});
        for (size_t i = 0; i < taken; ++i) {
            hits.push_back({packed_.weight_of(run.first + i), run.first + i, codes.size()});
        }
        codes.emplace_back(run.code);
    });
    if (limit == 0) return {};
    if (hits.size() > limit) {
        std::vector<int64_t> weights;
        weights.reserve(hits.size());
        for (const Hit &hit : hits) weights.push_back(hit.weight);
        const auto last = weights.begin() + static_cast<std::ptrdiff_t>(limit - 1);
        std::nth_element(weights.begin(), last, weights.end(), std::greater<int64_t>());
        const int64_t lightest = *last;
        hits.erase(std::remove_if(hits.begin(), hits.end(), [&](const Hit &hit) { return hit.weight < lightest; }),
                   hits.end());
    }
    resources::TextCache texts;
    std::vector<resources::PackedEntry> result;
    result.reserve(hits.size());
    for (const Hit &hit : hits) {
        resources::PackedEntry entry;
        if (packed_.entry_at(hit.index, codes[hit.code], texts, entry)) result.push_back(std::move(entry));
    }
    std::sort(result.begin(), result.end(), [](const resources::PackedEntry &a, const resources::PackedEntry &b) {
        if (a.weight != b.weight) return a.weight > b.weight;
        if (a.text != b.text) return a.text < b.text;
        return a.code < b.code;
    });
    if (result.size() > limit) result.resize(limit);
    return result;
}

std::vector<const WordItem *> Dictionary::lookup_prefix(const std::string &key, size_t limit) const {
    if (key.empty()) return {};
    const std::string needle = key + "'";
    return remember(by_prefix_, 'p' + std::to_string(limit) + ':' + needle, [&] {
        Scan first_in_code_order;
        first_in_code_order.at_most = limit;
        return heaviest_under(needle, first_in_code_order, limit);
    });
}

std::vector<const WordItem *> Dictionary::lookup_raw_prefix(const std::string &prefix, size_t limit) const {
    if (prefix.empty()) return {};
    Cache &cache = contents_ == Contents::English && prefix.size() == 1 ? by_initial_ : by_prefix_;
    return remember(cache, 'r' + std::to_string(limit) + ':' + prefix, [&] {
        Scan scan;
        if (contents_ == Contents::Chinese) {
            scan.per_code = kRawPrefixPerKey;
            scan.last_code_from = kRawPrefixScan;
        }
        return heaviest_under(prefix, scan, limit);
    });
}

std::vector<const WordItem *> Dictionary::lookup_letters(const std::string &prefix, size_t limit) const {
    if (prefix.empty()) return {};
    return remember(by_prefix_, 'l' + std::to_string(limit) + ':' + prefix, [&] {
        Scan words;
        words.letters_only = true;
        return heaviest_under(prefix, words, limit);
    });
}

void Dictionary::each_word(const std::string &prefix, const WordVisitor &visit) const {
    resources::TextCache texts;
    resources::PackedEntry entry;
    packed_.visit_codes(prefix, [&](const resources::CodeRun &run) {
        for (size_t i = 0; i < run.count; ++i) {
            if (packed_.entry_at(run.first + i, run.code, texts, entry)) visit(entry.text, clamped(entry.weight));
        }
    });
}

std::vector<WordItem> Dictionary::lookup_text(const std::string &text) const {
    std::vector<WordItem> words;
    for (auto &entry : packed_.lookup_text(text, kEvery)) words.push_back(to_word(std::move(entry)));
    return words;
}

const std::vector<WordItem> &Dictionary::entries() const {
    if (entries_.empty()) {
        entries_.reserve(packed_.size());
        resources::TextCache texts;
        packed_.visit_codes("", [&](const resources::CodeRun &run) {
            for (size_t i = 0; i < run.count; ++i) {
                resources::PackedEntry entry;
                if (packed_.entry_at(run.first + i, run.code, texts, entry)) {
                    entries_.push_back(to_word(std::move(entry)));
                }
            }
        });
    }
    return entries_;
}

int64_t Dictionary::syllable_weight(const std::string &syllable) const {
    if (syllable.find('\'') != std::string::npos) return 0;
    const auto found = syllable_weight_.find(syllable);
    if (found != syllable_weight_.end()) return found->second;
    int64_t total = 0;
    for (const auto &entry : packed_.lookup(syllable, kEvery)) total += clamped(entry.weight);
    if (total != 0) syllable_weight_.emplace(syllable, total);
    return total;
}

} // namespace msime
