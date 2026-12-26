#include "msime/resources/dictionary.h"

#include <algorithm>
#include <cstring>
#include <fstream>

namespace msime {

namespace {

uint16_t read_u16(const unsigned char *p) {
    return static_cast<uint16_t>(p[0]) | (static_cast<uint16_t>(p[1]) << 8);
}
uint32_t read_u32(const unsigned char *p) {
    return static_cast<uint32_t>(p[0]) | (static_cast<uint32_t>(p[1]) << 8) | (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}
int32_t read_i32(const unsigned char *p) {
    return static_cast<int32_t>(read_u32(p));
}

} // namespace

bool Dictionary::load(const std::string &path) {
    ++revision_;
    loaded_ = false;
    english_ = false;
    items_.clear();
    by_key_.clear();
    by_jp_.clear();
    sorted_keys_.clear();
    syllable_weight_.clear();
    by_text_.clear();

    std::ifstream in(path, std::ios::binary);
    if (!in) return false;
    std::string blob((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
    if (blob.size() < 16 || blob.compare(0, 8, "MSIME_D1") != 0) return false;
    const auto *base = reinterpret_cast<const unsigned char *>(blob.data());
    const uint32_t version = read_u32(base + 8);
    const uint32_t count = read_u32(base + 12);
    if (version != 1 && version != 2) return false;

    items_.reserve(count);
    size_t offset = 16;
    for (uint32_t i = 0; i < count; ++i) {
        if (offset + 2 > blob.size()) break;
        uint16_t key_len = read_u16(base + offset);
        offset += 2;
        if (offset + key_len + 2 > blob.size()) break;
        std::string key(reinterpret_cast<const char *>(base + offset), key_len);
        offset += key_len;
        uint16_t jp_len = read_u16(base + offset);
        offset += 2;
        if (offset + jp_len + 2 > blob.size()) break;
        std::string jp(reinterpret_cast<const char *>(base + offset), jp_len);
        offset += jp_len;
        uint16_t value_len = read_u16(base + offset);
        offset += 2;
        if (offset + value_len + 4 > blob.size()) break;
        std::string value(reinterpret_cast<const char *>(base + offset), value_len);
        offset += value_len;
        int32_t weight = read_i32(base + offset);
        offset += 4;

        WordItem item;
        item.key = std::move(key);
        item.jp = std::move(jp);
        item.value = std::move(value);
        item.weight = weight;
        items_.push_back(std::move(item));
    }

    if (version == 2) {
        english_ = true;
        // English dictionary: index by lowercased word (the key itself).
        by_key_.reserve(items_.size());
        sorted_keys_.reserve(items_.size());
        for (const auto &item : items_) {
            auto &bucket = by_key_[item.key];
            if (bucket.empty()) sorted_keys_.push_back(item.key);
            bucket.push_back(&item);
        }
        auto by_weight = [](const WordItem *a, const WordItem *b) {
            if (a->weight != b->weight) return a->weight > b->weight;
            return a->value < b->value;
        };
        for (auto &entry : by_key_) std::sort(entry.second.begin(), entry.second.end(), by_weight);
        std::sort(sorted_keys_.begin(), sorted_keys_.end());
        loaded_ = true;
        return true;
    }

    by_key_.reserve(items_.size() / 2 + 1);
    by_jp_.reserve(items_.size() / 2 + 1);
    for (const auto &item : items_) {
        by_key_[item.key].push_back(&item);
        if (!item.jp.empty()) by_jp_[item.jp].push_back(&item);
    }
    auto by_weight = [](const WordItem *a, const WordItem *b) {
        if (a->weight != b->weight) return a->weight > b->weight;
        return a->value < b->value;
    };
    sorted_keys_.reserve(by_key_.size());
    for (auto &entry : by_key_) {
        std::sort(entry.second.begin(), entry.second.end(), by_weight);
        sorted_keys_.push_back(entry.first);
        // Single-syllable (single character) weights feed the nine-key prior.
        if (entry.first.find('\'') == std::string::npos) {
            int64_t total = 0;
            for (const auto *item : entry.second) total += item->weight;
            syllable_weight_[entry.first] = total;
        }
    }
    for (auto &entry : by_jp_) {
        std::sort(entry.second.begin(), entry.second.end(), by_weight);
    }
    std::sort(sorted_keys_.begin(), sorted_keys_.end());
    loaded_ = true;
    return true;
}

const std::vector<const WordItem *> &Dictionary::lookup(const std::string &key) const {
    static const std::vector<const WordItem *> empty;
    auto found = by_key_.find(key);
    return found == by_key_.end() ? empty : found->second;
}

const std::vector<const WordItem *> &Dictionary::lookup_jp(const std::string &jp) const {
    static const std::vector<const WordItem *> empty;
    auto found = by_jp_.find(jp);
    return found == by_jp_.end() ? empty : found->second;
}

std::vector<const WordItem *> Dictionary::lookup_prefix(const std::string &key, size_t limit) const {
    std::vector<const WordItem *> result;
    if (key.empty()) return result;
    const std::string needle = key + "'";
    auto it = std::lower_bound(sorted_keys_.begin(), sorted_keys_.end(), needle);
    for (; it != sorted_keys_.end() && result.size() < limit; ++it) {
        if (it->compare(0, needle.size(), needle) != 0) break;
        auto found = by_key_.find(*it);
        if (found == by_key_.end()) continue;
        for (const auto *item : found->second) {
            result.push_back(item);
            if (result.size() >= limit) break;
        }
    }
    std::sort(result.begin(), result.end(), [](const WordItem *a, const WordItem *b) {
        if (a->weight != b->weight) return a->weight > b->weight;
        return a->value < b->value;
    });
    if (result.size() > limit) result.resize(limit);
    return result;
}

std::vector<const WordItem *> Dictionary::lookup_raw_prefix(const std::string &prefix, size_t limit) const {
    std::vector<const WordItem *> result;
    if (prefix.empty()) return result;
    auto it = std::lower_bound(sorted_keys_.begin(), sorted_keys_.end(), prefix);
    for (; it != sorted_keys_.end(); ++it) {
        if (it->compare(0, prefix.size(), prefix) != 0) break;
        auto found = by_key_.find(*it);
        if (found == by_key_.end()) continue;
        const size_t taken = english_ ? found->second.size() : std::min<size_t>(found->second.size(), 3);
        result.insert(result.end(), found->second.begin(), found->second.begin() + static_cast<std::ptrdiff_t>(taken));
        if (!english_ && result.size() >= 4000) break;
    }
    std::sort(result.begin(), result.end(), [](const WordItem *a, const WordItem *b) {
        if (a->weight != b->weight) return a->weight > b->weight;
        return a->value < b->value;
    });
    if (result.size() > limit) result.resize(limit);
    return result;
}

bool Dictionary::has_prefix(const std::string &prefix) const {
    const auto it = std::lower_bound(sorted_keys_.begin(), sorted_keys_.end(), prefix);
    return it != sorted_keys_.end() && it->compare(0, prefix.size(), prefix) == 0;
}

std::vector<WordItem> Dictionary::lookup_text(const std::string &text) const {
    if (by_text_.empty()) {
        by_text_.reserve(items_.size());
        for (const auto &item : items_) by_text_.emplace(item.value, &item);
    }
    std::vector<WordItem> result;
    const auto range = by_text_.equal_range(text);
    for (auto it = range.first; it != range.second; ++it) result.push_back(*it->second);
    return result;
}

int64_t Dictionary::syllable_weight(const std::string &syllable) const {
    auto found = syllable_weight_.find(syllable);
    return found == syllable_weight_.end() ? 0 : found->second;
}

} // namespace msime
