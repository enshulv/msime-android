#pragma once

#include "msime/learning/user_store.h"
#include "support.h"

#include <cstddef>
#include <functional>
#include <map>
#include <mutex>
#include <set>

namespace store_test {

using namespace msime::learning;

class MemoryFiles : public Files {
  public:
    std::map<std::string, std::string> contents() const {
        const std::lock_guard<std::mutex> lock(mutex_);
        return files_;
    }

    std::string content(const std::string &path) const {
        const std::lock_guard<std::mutex> lock(mutex_);
        auto found = files_.find(path);
        return found == files_.end() ? std::string() : found->second;
    }

    void load(std::map<std::string, std::string> contents) {
        const std::lock_guard<std::mutex> lock(mutex_);
        files_ = std::move(contents);
    }

    void set(const std::string &path, std::string content) {
        const std::lock_guard<std::mutex> lock(mutex_);
        files_[path] = std::move(content);
    }

    void erase(const std::string &path) {
        const std::lock_guard<std::mutex> lock(mutex_);
        files_.erase(path);
    }

    void set_unreadable(const std::string &path) {
        const std::lock_guard<std::mutex> lock(mutex_);
        unreadable_.insert(path);
    }

    std::vector<std::string> synced() const {
        const std::lock_guard<std::mutex> lock(mutex_);
        return synced_;
    }

    void clear_synced() {
        const std::lock_guard<std::mutex> lock(mutex_);
        synced_.clear();
    }

    void set_during_read(std::function<void(const std::string &)> hook) {
        const std::lock_guard<std::mutex> lock(mutex_);
        during_read_ = std::move(hook);
    }

    void set_during_write(std::function<void(const std::string &)> hook) {
        const std::lock_guard<std::mutex> lock(mutex_);
        during_write_ = std::move(hook);
    }

    void reset_mutations() {
        const std::lock_guard<std::mutex> lock(mutex_);
        mutations_ = 0;
    }

    void set_crash_at(int step) {
        const std::lock_guard<std::mutex> lock(mutex_);
        crash_at_ = step;
    }

    void set_torn_percent(int percent) {
        const std::lock_guard<std::mutex> lock(mutex_);
        torn_percent_ = percent;
    }

    void set_full(bool full) {
        const std::lock_guard<std::mutex> lock(mutex_);
        full_ = full;
    }

    bool crashed() const {
        const std::lock_guard<std::mutex> lock(mutex_);
        return crashed_;
    }

    ReadResult read(const std::string &path, std::string &content) override {
        content.clear();
        std::function<void(const std::string &)> hook;
        {
            const std::lock_guard<std::mutex> lock(mutex_);
            hook = during_read_;
        }
        if (hook) hook(path);
        const std::lock_guard<std::mutex> lock(mutex_);
        if (unreadable_.count(path)) return ReadResult::Failed;
        auto found = files_.find(path);
        if (found == files_.end()) return ReadResult::Missing;
        content = found->second;
        return ReadResult::Ok;
    }

    bool append(const std::string &path, std::string_view bytes) override { return put(path, bytes, false); }
    bool write(const std::string &path, std::string_view bytes) override { return put(path, bytes, true); }

    bool sync(const std::string &path) override {
        const std::lock_guard<std::mutex> lock(mutex_);
        bool torn = false;
        if (!alive(torn)) return false;
        synced_.push_back(path);
        return true;
    }

    bool rename(const std::string &from, const std::string &to) override {
        const std::lock_guard<std::mutex> lock(mutex_);
        bool torn = false;
        if (!alive(torn)) return false;
        auto found = files_.find(from);
        if (found == files_.end()) return false;
        std::string content = std::move(found->second);
        files_.erase(found);
        files_[to] = std::move(content);
        return true;
    }

    bool remove(const std::string &path) override {
        const std::lock_guard<std::mutex> lock(mutex_);
        bool torn = false;
        if (!alive(torn)) return false;
        return files_.erase(path) > 0;
    }

    bool make_directory(const std::string &) override { return !crashed(); }

    std::vector<std::string> list(const std::string &directory) override {
        const std::lock_guard<std::mutex> lock(mutex_);
        std::vector<std::string> names;
        const std::string prefix = directory + "/";
        for (const auto &file : files_) {
            if (file.first.compare(0, prefix.size(), prefix) != 0) continue;
            const std::string name = file.first.substr(prefix.size());
            if (name.find('/') == std::string::npos) names.push_back(name);
        }
        return names;
    }

    bool has(const std::string &path) const {
        const std::lock_guard<std::mutex> lock(mutex_);
        return files_.count(path) > 0;
    }

    size_t quarantined() { return list("u/quarantine").size(); }

  private:
    bool alive(bool &torn) {
        torn = false;
        if (crashed_) return false;
        if (mutations_++ == crash_at_) {
            crashed_ = true;
            torn = true;
            return false;
        }
        return true;
    }

    void keep(const std::string &path, std::string_view bytes, bool truncate, size_t length) {
        if (truncate) files_[path].clear();
        files_[path] += bytes.substr(0, length);
    }

    bool put(const std::string &path, std::string_view bytes, bool truncate) {
        std::function<void(const std::string &)> hook;
        {
            const std::lock_guard<std::mutex> lock(mutex_);
            const size_t partly = bytes.size() * static_cast<size_t>(torn_percent_) / 100;
            bool torn = false;
            if (!alive(torn)) {
                if (torn) keep(path, bytes, truncate, partly);
                return false;
            }
            if (full_) {
                keep(path, bytes, truncate, partly);
                return false;
            }
            keep(path, bytes, truncate, bytes.size());
            hook = during_write_;
        }
        if (hook) hook(path);
        return true;
    }

    mutable std::mutex mutex_;
    std::map<std::string, std::string> files_;
    std::set<std::string> unreadable_;
    std::vector<std::string> synced_;
    std::function<void(const std::string &)> during_read_;
    std::function<void(const std::string &)> during_write_;
    int mutations_ = 0;
    int crash_at_ = -1;
    int torn_percent_ = 0;
    bool crashed_ = false;
    bool full_ = false;
};

inline std::shared_ptr<MemoryFiles> memory() {
    return std::make_shared<MemoryFiles>();
}

inline std::shared_ptr<MemoryFiles> copy_of(const MemoryFiles &source) {
    auto files = memory();
    files->load(source.contents());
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
