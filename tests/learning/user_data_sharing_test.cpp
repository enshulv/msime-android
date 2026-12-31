#include "msime/learning/user_data.h"
#include "store_support.h"

#include <chrono>
#include <condition_variable>
#include <filesystem>
#include <future>
#include <mutex>
#include <stdexcept>
#include <thread>

using namespace store_test;

namespace {

constexpr std::chrono::milliseconds kBlocked{300};
constexpr std::chrono::seconds kPrompt{20};

struct Gate {
    std::mutex mutex;
    std::condition_variable changed;
    bool reached = false;
    bool released = false;

    void hold() {
        std::unique_lock<std::mutex> lock(mutex);
        reached = true;
        changed.notify_all();
        changed.wait(lock, [this] { return released; });
    }

    void wait_until_reached() {
        std::unique_lock<std::mutex> lock(mutex);
        changed.wait(lock, [this] { return reached; });
    }

    void release() {
        const std::lock_guard<std::mutex> lock(mutex);
        released = true;
        changed.notify_all();
    }
};

struct HookedFiles : MemoryFiles {
    std::function<void(const std::string &)> before_read;
    std::function<void(const std::string &)> before_rename;
    std::function<void()> when_dropped;

    ~HookedFiles() override {
        if (when_dropped) when_dropped();
    }

    ReadResult read(const std::string &path, std::string &content) override {
        if (before_read) before_read(path);
        return MemoryFiles::read(path, content);
    }

    bool rename(const std::string &from, const std::string &to) override {
        if (before_rename) before_rename(to);
        return MemoryFiles::rename(from, to);
    }
};

void added(UserData &data, const std::string &key, const std::string &text) {
    data.words().commit({EntryRecord{{msime::DictionaryKind::Pinyin, key, text}, kWeightUnit, 0, Origin::Added, 0}});
}

void outgrow_the_journal(UserData &data) {
    data.phrases().add("big", std::string(UserStore::kCompactionBytes, 'x'));
}

bool refused(const std::string &directory) {
    try {
        UserData::open_shared(directory, memory(), {});
    } catch (const std::logic_error &) {
        return true;
    }
    return false;
}

std::future<std::shared_ptr<UserData>> opening(const std::string &directory, std::shared_ptr<Files> files) {
    return std::async(std::launch::async, [directory, files] { return UserData::open_shared(directory, files, {}); });
}

void a_reopen_waits_until_the_last_holder_has_finished_closing() {
    auto files = std::make_shared<HookedFiles>();
    Gate gate;
    bool held = false;
    files->before_rename = [&](const std::string &to) {
        if (to != "u/snapshot.tsv" || held) return;
        held = true;
        gate.hold();
    };
    auto data = UserData::open_shared("u", files, {});
    added(*data, "a", "甲");
    outgrow_the_journal(*data);
    std::thread closer([&data] { data.reset(); });
    gate.wait_until_reached();

    auto reopened = opening("u", files);
    CHECK(reopened.wait_for(kBlocked) == std::future_status::timeout);
    gate.release();
    closer.join();

    auto next = reopened.get();
    CHECK(files->has("u/snapshot.tsv"));
    CHECK(next->words().size() == 1);
    CHECK(next->phrases().phrases().size() == 1);
}

void other_directories_do_not_wait_for_a_closing_one() {
    auto files = std::make_shared<HookedFiles>();
    Gate gate;
    files->before_rename = [&](const std::string &to) {
        if (to == "c/snapshot.tsv") gate.hold();
    };
    auto data = UserData::open_shared("c", files, {});
    outgrow_the_journal(*data);
    std::thread closer([&data] { data.reset(); });
    gate.wait_until_reached();

    auto other = opening("other", memory());
    CHECK(other.wait_for(kPrompt) == std::future_status::ready);
    CHECK(UserData::open("", {}) != nullptr);
    gate.release();
    closer.join();
}

void a_failed_opening_lets_the_waiting_one_through() {
    auto broken = std::make_shared<HookedFiles>();
    Gate gate;
    broken->before_read = [&](const std::string &) {
        gate.hold();
        throw std::runtime_error("unreadable");
    };
    auto failing = opening("f", broken);
    gate.wait_until_reached();

    auto other = opening("g", memory());
    CHECK(other.wait_for(kBlocked) == std::future_status::ready);
    auto waiting = opening("f", memory());
    CHECK(waiting.wait_for(kBlocked) == std::future_status::timeout);
    gate.release();

    bool threw = false;
    try {
        static_cast<void>(failing.get());
    } catch (const std::runtime_error &) {
        threw = true;
    }
    CHECK(threw);
    CHECK(waiting.wait_for(kPrompt) == std::future_status::ready);
    CHECK(waiting.get() != nullptr);
}

void the_closing_worker_cannot_reopen_its_own_directory() {
    auto files = std::make_shared<HookedFiles>();
    bool was_refused = false;
    files->before_rename = [&](const std::string &to) {
        if (to == "w/snapshot.tsv") was_refused = refused("w");
    };
    {
        auto data = UserData::open_shared("w", files, {});
        outgrow_the_journal(*data);
    }
    CHECK(was_refused);
    CHECK(UserData::open_shared("w", files, {})->phrases().phrases().size() == 1);
}

void the_closing_thread_cannot_reopen_its_own_directory() {
    bool was_refused = false;
    {
        auto files = std::make_shared<HookedFiles>();
        files->when_dropped = [&] { was_refused = refused("d"); };
        auto data = UserData::open_shared("d", std::move(files), {});
    }
    CHECK(was_refused);
    CHECK(!refused("d"));
}

void the_opening_thread_cannot_reopen_its_own_directory() {
    auto files = std::make_shared<HookedFiles>();
    bool was_refused = false;
    files->before_read = [&](const std::string &) {
        if (!was_refused) was_refused = refused("o");
    };
    auto data = UserData::open_shared("o", files, {});
    CHECK(was_refused);
    CHECK(data != nullptr);
}

void nothing_learned_is_lost_while_threads_open_write_and_close() {
    namespace fs = std::filesystem;
    constexpr int kThreads = 4;
    constexpr int kRounds = 40;
    constexpr int kCompactEvery = 8;
    const std::string directory = "reopened_userdata";
    fs::remove_all(directory);
    fs::create_directories(directory);
    std::mutex writing;
    std::vector<std::thread> threads;
    for (int thread = 0; thread < kThreads; ++thread) {
        threads.emplace_back([&, thread] {
            for (int round = 0; round < kRounds; ++round) {
                auto data = UserData::open(directory, {});
                const std::lock_guard<std::mutex> lock(writing);
                added(*data, "a", std::to_string(thread) + "-" + std::to_string(round));
                if (round % kCompactEvery == 0) outgrow_the_journal(*data);
            }
        });
    }
    for (std::thread &thread : threads) thread.join();
    {
        auto data = UserData::open(directory, {});
        CHECK(data->words().size() == size_t{kThreads} * kRounds);
    }
    fs::remove_all(directory);
}

} // namespace

int main() {
    a_reopen_waits_until_the_last_holder_has_finished_closing();
    the_closing_worker_cannot_reopen_its_own_directory();
    nothing_learned_is_lost_while_threads_open_write_and_close();
    other_directories_do_not_wait_for_a_closing_one();
    a_failed_opening_lets_the_waiting_one_through();
    the_closing_thread_cannot_reopen_its_own_directory();
    the_opening_thread_cannot_reopen_its_own_directory();
    return report();
}
