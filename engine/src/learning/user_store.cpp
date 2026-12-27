#include "msime/learning/user_store.h"

#include "learning/line_format.h"
#include "learning/store_files.h"

#include <algorithm>

namespace msime {
namespace learning {

namespace {

constexpr size_t kRetryGrowthBytes = size_t{64} << 10;

std::string header(const char *type) {
    return std::string("H\t") + store_file::kMagic + '\t' + std::to_string(UserStore::kFormatVersion) + '\t' + type;
}

std::string journal_line(uint64_t sequence, const std::vector<Record> &records) {
    std::string content = std::to_string(sequence) + '\t';
    for (size_t i = 0; i < records.size(); ++i) {
        if (i != 0) content.push_back(kRecordSeparator);
        content += encode_record(records[i]);
    }
    return checksummed(content);
}

bool is_counted(const Record &record) {
    const auto *entry = std::get_if<EntryRecord>(&record);
    return entry && entry->counted;
}

std::string snapshot_of(const UserState &state, uint64_t sequence) {
    if (state.holds_counted_entries()) return {};
    std::string out = checksummed(header("snapshot") + '\t' + std::to_string(sequence));
    const std::vector<Record> records = state.records();
    for (const Record &record : records) out += checksummed(encode_record(record));
    out += checksummed("E\t" + std::to_string(records.size()));
    return out;
}

} // namespace

UserStore::UserStore(std::string directory, std::shared_ptr<Files> files, const Upgrade &upgrade)
    : directory_(std::move(directory)), files_(std::move(files)) {
    load(upgrade);
}

std::string UserStore::path(const char *name) const {
    return directory_ + '/' + name;
}

bool UserStore::commit(const std::vector<Record> &records, UnsavedChange if_unsaved) {
    if (records.empty()) return true;
    const std::lock_guard<std::mutex> lock(mutex_);
    if (if_unsaved == UnsavedChange::Discard) return commit_whole(records);
    for (const Record &record : records) state_.apply(record);
    if (refuses_writes()) return false;
    if (holding_) {
        held_.insert(held_.end(), records.begin(), records.end());
        return true;
    }
    return write_line(records);
}

bool UserStore::commit_whole(const std::vector<Record> &records) {
    if (refuses_writes()) return false;
    const size_t waiting = pending_.size();
    if (!write_line(records)) {
        pending_.resize(waiting);
        return false;
    }
    for (const Record &record : records) state_.apply(record);
    return true;
}

bool UserStore::read_only() const {
    const std::lock_guard<std::mutex> lock(mutex_);
    return refuses_writes();
}

void UserStore::reserve_entries(size_t count) {
    const std::lock_guard<std::mutex> lock(mutex_);
    state_.reserve_entries(count);
}

void UserStore::hold() {
    const std::lock_guard<std::mutex> lock(mutex_);
    holding_ = true;
}

bool UserStore::release() {
    const std::lock_guard<std::mutex> lock(mutex_);
    holding_ = false;
    if (held_.empty()) return true;
    const std::vector<Record> records = std::move(held_);
    held_.clear();
    return write_line(records);
}

bool UserStore::write_line(const std::vector<Record> &records) {
    if (std::any_of(records.begin(), records.end(), is_counted)) return false;
    pending_ += journal_line(next_sequence_++, records);
    return append_pending();
}

bool UserStore::append_pending() {
    std::string bytes;
    if (journal_needs_newline_) bytes.push_back('\n');
    if (journal_bytes_ == 0 || journal_header_outdated_) bytes += checksummed(header("journal"));
    bytes += pending_;
    if (!files_->append(path(store_file::kJournal), bytes)) {
        journal_needs_newline_ = true;
        return false;
    }
    journal_bytes_ += bytes.size();
    journal_needs_newline_ = false;
    journal_header_outdated_ = false;
    pending_.clear();
    return true;
}

bool UserStore::adopt(const std::vector<Record> &records) {
    {
        const std::lock_guard<std::mutex> lock(mutex_);
        for (const Record &record : records) state_.apply(record);
        ++next_sequence_;
    }
    return compact();
}

std::string UserStore::encode_state() const {
    const std::lock_guard<std::mutex> lock(mutex_);
    return snapshot_of(state_, next_sequence_ - 1);
}

bool UserStore::remove_stored() {
    bool removed = true;
    for (const char *folder : {store_file::kQuarantine, store_file::kSeeds}) {
        const std::string directory = path(folder);
        for (const std::string &name : files_->list(directory))
            removed = files_->remove(directory + '/' + name) && removed;
    }
    for (const char *name : {store_file::kSnapshot, store_file::kNewSnapshot, store_file::kPreviousSnapshot,
                             store_file::kJournal, store_file::kPreviousJournal}) {
        std::string content;
        if (files_->read(path(name), content) != ReadResult::Missing) removed = files_->remove(path(name)) && removed;
    }
    if (!removed) return false;
    std::string marker;
    const ReadResult pending = files_->read(path(store_file::kClearPending), marker);
    if (pending != ReadResult::Ok) return pending == ReadResult::Missing;
    if (!files_->remove(path(store_file::kClearPending))) return false;
    files_->sync(directory_);
    return true;
}

bool UserStore::clear() {
    const std::lock_guard<std::mutex> only_one(compaction_mutex_);
    const std::lock_guard<std::mutex> lock(mutex_);
    const std::string marker = path(store_file::kClearPending);
    if (files_->write(marker, "1")) files_->sync(directory_);
    const bool removed = remove_stored();
    state_ = {};
    report_ = {};
    report_.clear_pending = !removed;
    pending_.clear();
    next_sequence_ = 1;
    snapshot_sequence_ = 0;
    previous_journal_sequence_ = 0;
    snapshot_intact_ = false;
    previous_journal_exists_ = false;
    journal_needs_newline_ = false;
    journal_header_outdated_ = false;
    journal_bytes_ = 0;
    compaction_threshold_ = kCompactionBytes;
    return removed;
}

bool UserStore::sync() {
    if (read_only()) return false;
    const bool synced = files_->sync(path(store_file::kJournal));
    return files_->sync(directory_) && synced;
}

bool UserStore::persist() {
    if (read_only()) return false;
    const std::lock_guard<std::mutex> only_one(compaction_mutex_);
    bool current = false;
    bool previous = false;
    {
        const std::lock_guard<std::mutex> lock(mutex_);
        if (!pending_.empty() && !append_pending()) return false;
        current = journal_bytes_ > 0;
        previous = previous_journal_exists_;
    }
    if (current && !files_->sync(path(store_file::kJournal))) return false;
    if (previous && !files_->sync(path(store_file::kPreviousJournal))) return false;
    return files_->sync(directory_);
}

bool UserStore::compaction_due() const {
    const std::lock_guard<std::mutex> lock(mutex_);
    return !refuses_writes() && !report_.upgrade_pending && journal_bytes_ > compaction_threshold_;
}

bool UserStore::compact() {
    const std::lock_guard<std::mutex> only_one(compaction_mutex_);
    if (read_only() || report_.upgrade_pending) return false;
    files_->sync(path(store_file::kJournal));

    UserState copy;
    uint64_t sequence = 0;
    const auto failed = [this] {
        const std::lock_guard<std::mutex> lock(mutex_);
        compaction_threshold_ = journal_bytes_ + kRetryGrowthBytes;
        return false;
    };
    {
        const std::lock_guard<std::mutex> lock(mutex_);
        if (state_.holds_counted_entries()) return false;
        const bool previous_is_covered = !previous_journal_exists_ || previous_journal_sequence_ <= snapshot_sequence_;
        if (previous_is_covered && journal_bytes_ > 0 &&
            files_->rename(path(store_file::kJournal), path(store_file::kPreviousJournal))) {
            previous_journal_exists_ = true;
            previous_journal_sequence_ = next_sequence_ - 1;
            journal_bytes_ = 0;
            journal_needs_newline_ = false;
        }
        sequence = next_sequence_ - 1;
        copy = state_;
    }

    const std::string fresh = path(store_file::kNewSnapshot);
    if (!files_->write(fresh, snapshot_of(copy, sequence)) || !files_->sync(fresh)) return failed();
    if (snapshot_intact_) {
        if (!files_->rename(path(store_file::kSnapshot), path(store_file::kPreviousSnapshot))) return failed();
        snapshot_intact_ = false;
        snapshot_sequence_ = 0;
    }
    if (!files_->rename(fresh, path(store_file::kSnapshot))) return failed();
    files_->sync(directory_);

    const std::lock_guard<std::mutex> lock(mutex_);
    snapshot_intact_ = true;
    snapshot_sequence_ = sequence;
    compaction_threshold_ = kCompactionBytes;
    return true;
}

} // namespace learning
} // namespace msime
