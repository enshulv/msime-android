#pragma once

#include "msime/learning/user_store.h"
#include "support.h"

#include <cstddef>
#include <functional>
#include <map>
#include <set>

namespace store_test {

using namespace msime::learning;

struct MemoryFiles : Files {
    std::map<std::string, std::string> files;
    std::set<std::string> unreadable;
    std::vector<std::string> synced;
    std::function<void(const std::string &)> during_write;
    int mutations = 0;
    int crash_at = -1;
    int torn_percent = 0;
    bool crashed = false;
    bool full = false;

    bool alive(bool &torn) {
        torn = false;
        if (crashed) return false;
        if (mutations++ == crash_at) {
            crashed = true;
            torn = true;
            return false;
        }
        return true;
    }

    ReadResult read(const std::string &path, std::string &content) override {
        content.clear();
        if (unreadable.count(path)) return ReadResult::Failed;
        auto found = files.find(path);
        if (found == files.end()) return ReadResult::Missing;
        content = found->second;
        return ReadResult::Ok;
    }

    bool put(const std::string &path, std::string_view bytes, bool truncate) {
        bool torn = false;
        if (!alive(torn)) {
            if (torn) {
                if (truncate) files[path].clear();
                files[path] += bytes.substr(0, bytes.size() * static_cast<size_t>(torn_percent) / 100);
            }
            return false;
        }
        if (full) {
            if (truncate) files[path].clear();
            files[path] += bytes.substr(0, bytes.size() * static_cast<size_t>(torn_percent) / 100);
            return false;
        }
        if (truncate) files[path].clear();
        files[path] += bytes;
        if (during_write) during_write(path);
        return true;
    }

    bool append(const std::string &path, std::string_view bytes) override { return put(path, bytes, false); }
    bool write(const std::string &path, std::string_view bytes) override { return put(path, bytes, true); }

    bool sync(const std::string &path) override {
        bool torn = false;
        if (!alive(torn)) return false;
        synced.push_back(path);
        return true;
    }

    bool rename(const std::string &from, const std::string &to) override {
        bool torn = false;
        if (!alive(torn)) return false;
        auto found = files.find(from);
        if (found == files.end()) return false;
        std::string content = std::move(found->second);
        files.erase(found);
        files[to] = std::move(content);
        return true;
    }

    bool remove(const std::string &path) override {
        bool torn = false;
        if (!alive(torn)) return false;
        return files.erase(path) > 0;
    }

    bool make_directory(const std::string &) override { return !crashed; }

    std::vector<std::string> list(const std::string &directory) override {
        std::vector<std::string> names;
        const std::string prefix = directory + "/";
        for (const auto &file : files) {
            if (file.first.compare(0, prefix.size(), prefix) != 0) continue;
            const std::string name = file.first.substr(prefix.size());
            if (name.find('/') == std::string::npos) names.push_back(name);
        }
        return names;
    }

    bool has(const std::string &path) const { return files.count(path) > 0; }

    size_t quarantined() { return list("u/quarantine").size(); }
};

inline std::shared_ptr<MemoryFiles> memory() {
    return std::make_shared<MemoryFiles>();
}

inline std::shared_ptr<MemoryFiles> copy_of(const MemoryFiles &source) {
    auto files = memory();
    files->files = source.files;
    return files;
}

inline uint32_t crc32_of(const std::string &bytes) {
    uint32_t crc = 0xFFFFFFFFu;
    for (unsigned char byte : bytes) {
        crc ^= byte;
        for (int bit = 0; bit < 8; ++bit) crc = (crc >> 1) ^ (0xEDB88320u & (0u - (crc & 1u)));
    }
    return ~crc;
}

inline std::string line(const std::string &content) {
    char checksum[9];
    std::snprintf(checksum, sizeof(checksum), "%08x", crc32_of(content));
    return content + "\t" + checksum + "\n";
}

inline EntryRecord word(const std::string &key, const std::string &text, int64_t weight = 1) {
    return EntryRecord{{DictionaryKind::Pinyin, key, text}, weight, 0, Origin::Added, 100};
}

inline std::string words(const UserStore &store) {
    std::string out;
    for (const auto &item : store.state().entries()) {
        out += item.second.id.key + "/" + item.second.id.text + "/" + std::to_string(item.second.weight) + ";";
    }
    return out;
}

inline std::string everything(const UserStore &store) {
    std::string out;
    for (const Record &record : store.state().records()) {
        out += std::to_string(record.index());
        std::visit(
            [&](const auto &r) {
                using T = std::decay_t<decltype(r)>;
                auto add = [&](const std::string &value) { out += "," + value; };
                auto num = [&](int64_t value) { add(std::to_string(value)); };
                auto id = [&](const EntryId &v) {
                    num(static_cast<int>(v.kind));
                    add(v.key);
                    add(v.text);
                };
                auto context = [&](const Context &v) {
                    num(static_cast<int>(v.kind));
                    add(v.input);
                };
                if constexpr (std::is_same_v<T, EntryRecord>) {
                    id(r.id);
                    num(r.weight);
                    num(r.dictionary_weight);
                    num(static_cast<int>(r.origin));
                    num(r.time);
                } else if constexpr (std::is_same_v<T, DeleteRecord>) {
                    id(r.id);
                    num(r.time);
                } else if constexpr (std::is_same_v<T, RemoveRecord>) {
                    id(r.id);
                } else if constexpr (std::is_same_v<T, CountRecord>) {
                    context(r.context);
                    add(r.key);
                    add(r.text);
                    num(r.count);
                } else if constexpr (std::is_same_v<T, FixRecord>) {
                    context(r.context);
                    add(r.key);
                    add(r.text);
                    num(r.position);
                } else if constexpr (std::is_same_v<T, PhraseRecord>) {
                    add(r.code);
                    add(r.text);
                    num(r.weight);
                    num(r.time);
                } else if constexpr (std::is_same_v<T, PhraseRemoveRecord>) {
                    add(r.code);
                    add(r.text);
                    num(r.time);
                } else if constexpr (std::is_same_v<T, SourceRecord>) {
                    add(r.id);
                    add(r.name);
                    add(r.format);
                    num(static_cast<int>(r.status));
                    num(r.created);
                } else if constexpr (std::is_same_v<T, SlotRecord> || std::is_same_v<T, OrderRecord>) {
                    add(r.scope);
                    add(r.key);
                    add(r.value);
                } else if constexpr (std::is_same_v<T, RecentRecord>) {
                    context(r.context);
                    add(r.key);
                    add(r.text);
                } else if constexpr (std::is_same_v<T, PersonalRecord>) {
                    add(r.key);
                    add(r.text);
                    num(r.count);
                } else {
                    add(r.name);
                    add(r.value);
                }
            },
            record);
        out += ";";
    }
    return out;
}

} // namespace store_test
