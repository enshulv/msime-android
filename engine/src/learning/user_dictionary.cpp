#include "msime/learning/user_dictionary.h"

#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <sstream>

#if defined(_WIN32)
#include <io.h>
#else
#include <unistd.h>
#endif

namespace msime {

namespace {

bool write_file(const std::string &path, const std::string &content, bool durable) {
    std::FILE *file = std::fopen(path.c_str(), "wb");
    if (!file) return false;
    bool written = std::fwrite(content.data(), 1, content.size(), file) == content.size() && std::fflush(file) == 0;
#if defined(_WIN32)
    written = written && (!durable || _commit(_fileno(file)) == 0);
#else
    written = written && (!durable || fsync(fileno(file)) == 0);
#endif
    return std::fclose(file) == 0 && written;
}

bool replace_file(const std::string &path, const std::string &content, bool durable) {
    const std::string temporary = path + ".tmp";
    std::error_code error;
    if (!write_file(temporary, content, durable)) {
        std::filesystem::remove(temporary, error);
        return false;
    }
    std::filesystem::rename(temporary, path, error);
    return !error;
}

} // namespace

bool UserDictionary::load(const std::string &path) {
    path_ = path;
    words_.clear();
    unsynced_ = false;
    std::ifstream in(path);
    if (!in) {
        rebuild_index();
        return false;
    }
    std::string line;
    while (std::getline(in, line)) {
        if (line.empty() || line[0] == '#') continue;
        std::vector<std::string> parts = split(line, '\t');
        if (parts.size() < 2) continue;
        UserWord word;
        word.key = parts[0];
        word.value = parts[1];
        word.weight = parts.size() >= 3 ? std::max(1, std::atoi(parts[2].c_str())) : 1;
        if (word.key.empty() && word.value.empty()) continue;
        Segments segs = split_key(word.key);
        word.jp.clear();
        for (const auto &seg : segs) {
            if (!seg.empty()) word.jp.push_back(seg[0]);
        }
        words_.push_back(std::move(word));
    }
    rebuild_index();
    return true;
}

bool UserDictionary::save() {
    unsynced_ = true;
    return sync();
}

bool UserDictionary::save_deferred() {
    unsynced_ = true;
    return !path_.empty() && replace_file(path_, serialized(), false);
}

bool UserDictionary::sync() {
    if (!unsynced_) return true;
    if (path_.empty() || !replace_file(path_, serialized(), true)) return false;
    unsynced_ = false;
    return true;
}

std::string UserDictionary::serialized() const {
    std::ostringstream out;
    for (const auto &word : words_) {
        out << word.key << '\t' << word.value << '\t' << word.weight << '\n';
    }
    return out.str();
}

void UserDictionary::rebuild_index() {
    by_key_.clear();
    by_jp_.clear();
    for (const auto &word : words_) {
        by_key_[word.key].push_back(&word);
        if (!word.jp.empty()) by_jp_[word.jp].push_back(&word);
    }
    auto by_weight = [](const UserWord *a, const UserWord *b) {
        if (a->weight != b->weight) return a->weight > b->weight;
        return a->value < b->value;
    };
    for (auto &entry : by_key_) std::sort(entry.second.begin(), entry.second.end(), by_weight);
    for (auto &entry : by_jp_) std::sort(entry.second.begin(), entry.second.end(), by_weight);
}

bool UserDictionary::add(const std::string &key, const std::string &value, int32_t increment) {
    if (value.empty() || !is_plain_text(key) || !is_plain_text(value)) return false;
    for (auto &word : words_) {
        if (word.key == key && word.value == value) {
            word.weight += increment;
            rebuild_index();
            return true;
        }
    }
    UserWord word;
    word.key = key;
    word.value = value;
    word.weight = std::max(1, increment);
    Segments segs = split_key(key);
    for (const auto &seg : segs) {
        if (!seg.empty()) word.jp.push_back(seg[0]);
    }
    words_.push_back(std::move(word));
    rebuild_index();
    return true;
}

void UserDictionary::remove(const std::string &key, const std::string &value) {
    words_.erase(std::remove_if(words_.begin(), words_.end(),
                                [&](const UserWord &w) { return w.key == key && w.value == value; }),
                 words_.end());
    rebuild_index();
}

bool UserDictionary::remove_by_value(const std::string &value) {
    size_t before = words_.size();
    words_.erase(std::remove_if(words_.begin(), words_.end(), [&](const UserWord &w) { return w.value == value; }),
                 words_.end());
    if (words_.size() == before) return false;
    rebuild_index();
    return true;
}

bool UserDictionary::pin(const std::string &key, const std::string &value) {
    if (value.empty() || !is_plain_text(key) || !is_plain_text(value)) return false;
    for (auto &word : words_) {
        if (word.key == key && word.value == value) {
            word.weight = kPinnedWeight;
            rebuild_index();
            return true;
        }
    }
    UserWord word;
    word.key = key;
    word.value = value;
    word.weight = kPinnedWeight;
    Segments segs = split_key(key);
    for (const auto &seg : segs) {
        if (!seg.empty()) word.jp.push_back(seg[0]);
    }
    words_.push_back(std::move(word));
    rebuild_index();
    return true;
}

void UserDictionary::clear() {
    words_.clear();
    rebuild_index();
}

const std::vector<const UserWord *> &UserDictionary::lookup(const std::string &key) const {
    static const std::vector<const UserWord *> empty;
    auto found = by_key_.find(key);
    return found == by_key_.end() ? empty : found->second;
}

const std::vector<const UserWord *> &UserDictionary::lookup_jp(const std::string &jp) const {
    static const std::vector<const UserWord *> empty;
    auto found = by_jp_.find(jp);
    return found == by_jp_.end() ? empty : found->second;
}

std::vector<const UserWord *> UserDictionary::lookup_prefix(const std::string &prefix, size_t limit) const {
    std::vector<const UserWord *> result;
    for (const auto &word : words_) {
        if (starts_with(word.key, prefix)) result.push_back(&word);
    }
    std::sort(result.begin(), result.end(), [](const UserWord *a, const UserWord *b) {
        if (a->weight != b->weight) return a->weight > b->weight;
        return a->value < b->value;
    });
    if (result.size() > limit) result.resize(limit);
    return result;
}

int32_t UserDictionary::weight_of(const std::string &key, const std::string &value) const {
    for (const auto &word : words_) {
        if (word.key == key && word.value == value) return word.weight;
    }
    return 0;
}

} // namespace msime
