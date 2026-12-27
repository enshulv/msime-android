#pragma once

#include "msime/learning/user_store.h"

#include <chrono>
#include <condition_variable>
#include <mutex>
#include <thread>

namespace msime {
namespace learning {

class UserJournal {
  public:
    static constexpr std::chrono::milliseconds kSyncDelay{1000};

    UserJournal(const std::string &directory, std::shared_ptr<Files> files, const UserStore::Upgrade &upgrade);
    ~UserJournal();
    UserJournal(const UserJournal &) = delete;
    UserJournal &operator=(const UserJournal &) = delete;

    UserStore &store() { return store_; }
    const UserState &state() const { return store_.state(); }

    bool commit(const std::vector<Record> &records, UnsavedChange if_unsaved = UnsavedChange::KeepForLater);
    void hold() { store_.hold(); }
    void release();
    void flush_soon();
    std::thread::id worker_id();

  private:
    void mark(bool urgent);
    void maintain();

    UserStore store_;
    std::mutex mutex_;
    std::condition_variable wake_;
    bool dirty_ = false;
    bool urgent_ = false;
    bool stopping_ = false;
    std::thread worker_;
};

} // namespace learning
} // namespace msime
