#include "learning/user_journal.h"

namespace msime {
namespace learning {

UserJournal::UserJournal(const std::string &directory, std::shared_ptr<Files> files)
    : store_(directory, std::move(files)) {}

UserJournal::~UserJournal() {
    {
        const std::lock_guard<std::mutex> lock(mutex_);
        stopping_ = true;
    }
    wake_.notify_all();
    if (worker_.joinable()) worker_.join();
}

void UserJournal::commit(const std::vector<Record> &records) {
    store_.commit(records);
    mark(false);
}

void UserJournal::flush_soon() {
    mark(true);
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
