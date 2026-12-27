#include "learning/user_journal.h"

namespace msime {
namespace learning {

UserJournal::UserJournal(const std::string &directory, std::shared_ptr<Files> files, const UserStore::Upgrade &upgrade)
    : store_(directory, std::move(files), upgrade) {}

UserJournal::~UserJournal() {
    {
        const std::lock_guard<std::mutex> lock(mutex_);
        stopping_ = true;
    }
    wake_.notify_all();
    if (worker_.joinable()) worker_.join();
}

bool UserJournal::commit(const std::vector<Record> &records, UnsavedChange if_unsaved) {
    const bool stored = store_.commit(records, if_unsaved);
    mark(false);
    return stored;
}

void UserJournal::release() {
    store_.release();
    mark(false);
}

void UserJournal::flush_soon() {
    mark(true);
}

std::thread::id UserJournal::worker_id() {
    const std::lock_guard<std::mutex> lock(mutex_);
    return worker_.get_id();
}

void UserJournal::mark(bool urgent) {
    {
        const std::lock_guard<std::mutex> lock(mutex_);
        dirty_ = true;
        urgent_ = urgent_ || urgent;
        if (!worker_.joinable()) worker_ = std::thread([this] { maintain(); });
    }
    wake_.notify_all();
}

void UserJournal::maintain() {
    std::unique_lock<std::mutex> lock(mutex_);
    while (true) {
        wake_.wait(lock, [this] { return dirty_ || stopping_; });
        if (!dirty_) return;
        wake_.wait_for(lock, kSyncDelay, [this] { return urgent_ || stopping_; });
        dirty_ = false;
        urgent_ = false;
        lock.unlock();
        store_.sync();
        if (store_.compaction_due()) store_.compact();
        lock.lock();
    }
}

} // namespace learning
} // namespace msime
