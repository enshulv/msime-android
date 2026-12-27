#pragma once

#include "msime/learning/files.h"
#include "msime/learning/records.h"
#include "msime/learning/user_state.h"

#include <cstddef>
#include <cstdint>
#include <functional>
#include <map>
#include <memory>
#include <mutex>
#include <optional>
#include <set>
#include <string>
#include <string_view>
#include <vector>

namespace msime {
namespace learning {

struct OlderWords {
    std::map<EntryId, EntryRecord> overtaken;
    std::map<EntryId, Record> taken_out;
    std::set<EntryId> removed_since;
};

struct LoadReport {
    size_t skipped_lines = 0;
    bool newer_format = false;
    bool read_failed = false;
    bool upgrade_pending = false;
    bool clear_pending = false;
};

class UserStore {
  public:
    static constexpr int kFormatVersion = 2;
    static constexpr size_t kCompactionBytes = size_t{1} << 20;

    using Upgrade = std::function<bool(UserState &state, const OlderWords &older)>;

    UserStore(std::string directory, std::shared_ptr<Files> files, const Upgrade &upgrade = {});

    const UserState &state() const { return state_; }
    void reserve_entries(size_t count);
    const LoadReport &report() const { return report_; }
    bool read_only() const;

    bool commit(const std::vector<Record> &records, UnsavedChange if_unsaved = UnsavedChange::KeepForLater);
    // Between hold() and release() changes apply at once and reach the journal as one line.
    void hold();
    bool release();
    bool sync();
    // Writes what an earlier failed commit left behind and syncs every file that holds committed records.
    bool persist();
    bool compaction_due() const;
    bool compact();
    bool adopt(const std::vector<Record> &records);
    std::string encode_state() const;
    bool clear();
    void quarantine(const std::string &name, std::string_view content);

  private:
    void load(const Upgrade &upgrade);
    bool commit_whole(const std::vector<Record> &records);
    bool write_line(const std::vector<Record> &records);
    bool append_pending();
    bool refuses_writes() const { return report_.newer_format || report_.read_failed || report_.clear_pending; }
    bool remove_stored();
    std::string path(const char *name) const;

    std::string directory_;
    std::shared_ptr<Files> files_;
    mutable std::mutex mutex_;
    std::mutex compaction_mutex_;
    UserState state_;
    LoadReport report_;
    std::string pending_;
    std::vector<Record> held_;
    bool holding_ = false;
    uint64_t next_sequence_ = 1;
    uint64_t snapshot_sequence_ = 0;
    uint64_t previous_journal_sequence_ = 0;
    bool snapshot_intact_ = false;
    bool previous_journal_exists_ = false;
    bool journal_needs_newline_ = false;
    bool journal_header_outdated_ = false;
    size_t journal_bytes_ = 0;
    size_t compaction_threshold_ = kCompactionBytes;
};

} // namespace learning
} // namespace msime
