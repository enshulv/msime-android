#include "msime/learning/user_store.h"

#include "learning/line_format.h"
#include "learning/store_files.h"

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

std::string snapshot_of(const UserState &state, uint64_t sequence) {
    std::string out = checksummed(header("snapshot") + '\t' + std::to_string(sequence));
    const std::vector<Record> records = state.records();
    for (const Record &record : records) out += checksummed(encode_record(record));
    out += checksummed("E\t" + std::to_string(records.size()));
    return out;
}

} // namespace

UserStore::UserStore(std::string directory, std::shared_ptr<Files> files)
    : directory_(std::move(directory)), files_(std::move(files)) {
    load();
}

std::string UserStore::path(const char *name) const {
    return directory_ + '/' + name;
}

bool UserStore::commit(const std::vector<Record> &records) {
    if (records.empty()) return true;
    const std::lock_guard<std::mutex> lock(mutex_);
    for (const Record &record : records) state_.apply(record);
    if (read_only()) return false;
    pending_ += journal_line(next_sequence_++, records);
    std::string bytes;
    if (journal_needs_newline_) bytes.push_back('\n');
    if (journal_bytes_ == 0) bytes += checksummed(header("journal"));
    bytes += pending_;
    if (!files_->append(path(store_file::kJournal), bytes)) {
        journal_needs_newline_ = true;
        return false;
    }
    journal_bytes_ += bytes.size();
    journal_needs_newline_ = false;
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

bool UserStore::sync() {
    if (read_only()) return false;
    const bool synced = files_->sync(path(store_file::kJournal));
    return files_->sync(directory_) && synced;
}

bool UserStore::compaction_due() const {
    const std::lock_guard<std::mutex> lock(mutex_);
    return !read_only() && journal_bytes_ > compaction_threshold_;
}

bool UserStore::compact() {
    const std::lock_guard<std::mutex> only_one(compaction_mutex_);
    if (read_only()) return false;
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
