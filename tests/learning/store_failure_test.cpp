#include "store_support.h"

#include <chrono>
#include <filesystem>
#include <future>
#include <unistd.h>

using namespace store_test;

namespace {

void a_failed_write_is_kept_in_memory_and_written_next_time() {
    for (int torn : {0, 50, 99}) {
        auto files = memory();
        UserStore store("u", files);
        store.commit({word("a", "甲")});
        files->set_full(true);
        files->set_torn_percent(torn);
        CHECK(!store.commit({word("b", "乙")}));
        CHECK(!store.commit({word("c", "丙")}));
        CHECK(words(store) == "a/甲/1;b/乙/1;c/丙/1;");
        files->set_full(false);
        CHECK(store.commit({word("d", "丁")}));
        UserStore reloaded("u", files);
        CHECK(words(reloaded) == words(store));
    }
}

void a_full_disk_leaves_the_old_snapshot_usable() {
    auto files = memory();
    UserStore store("u", files);
    store.commit({word("a", "甲")});
    store.compact();
    store.commit({word("b", "乙")});
    files->set_full(true);
    files->set_torn_percent(50);
    CHECK(!store.compact());
    UserStore reloaded("u", files);
    CHECK(words(reloaded) == "a/甲/1;b/乙/1;");
}

void a_newer_format_is_read_and_never_written() {
    auto files = memory();
    files->set("u/snapshot.tsv",
               line("H\tmsime-userdata\t3\tsnapshot\t1") + line("meta\ta\t1") + line("teleport\tx") + line("E\t2"));
    files->set("u/journal.tsv", line("H\tmsime-userdata\t3\tjournal") + line("2\tmeta\tb\t1"));
    files->set("u/seeds/unknown.tsv", "keep");
    const auto before = files->contents();
    UserStore store("u", files);
    CHECK(store.read_only());
    CHECK(store.report().newer_format);
    CHECK(store.state().meta("a") && store.state().meta("b"));
    CHECK(files->quarantined() == 2);
    CHECK(!store.commit({MetaRecord{"c", "1"}}));
    CHECK(store.state().meta("c") != nullptr);
    CHECK(!store.compact());
    CHECK(!store.compaction_due());
    for (const auto &file : before) CHECK(files->content(file.first) == file.second);
    CHECK(files->contents().size() == before.size() + 2);
}

void unreadable_data_is_left_alone() {
    for (const char *name : {"u/snapshot.tsv", "u/snapshot.prev.tsv", "u/journal.tsv", "u/journal.prev.tsv"}) {
        auto files = memory();
        {
            UserStore store("u", files);
            store.commit({word("a", "甲")});
            store.compact();
            store.commit({word("b", "乙")});
        }
        files->set(name, files->content(name));
        files->set_unreadable(name);
        const auto before = files->contents();
        UserStore store("u", files);
        CHECK(store.read_only());
        CHECK(store.report().read_failed);
        CHECK(store.state().records().empty());
        CHECK(!store.commit({word("c", "丙")}));
        CHECK(!store.compact());
        CHECK(files->contents() == before);
    }
}

void sync_reaches_the_journal() {
    auto files = memory();
    UserStore store("u", files);
    store.commit({word("a", "甲")});
    files->clear_synced();
    CHECK(store.sync());
    CHECK(!files->synced().empty() && files->synced().front() == "u/journal.tsv");
}

void a_flush_arriving_after_clearing_brings_nothing_back() {
    auto files = memory();
    UserStore store("u", files);
    store.commit({word("a", "甲")});
    files->set_full(true);
    CHECK(!store.commit({word("b", "乙")}));
    files->set_full(false);
    CHECK(store.clear());
    store.sync();
    CHECK(store.persist());
    store.compact();
    for (const auto &file : files->contents()) {
        CHECK(file.second.find("甲") == std::string::npos);
        CHECK(file.second.find("乙") == std::string::npos);
    }
    CHECK(words(UserStore("u", files)).empty());
}

class PausedRemoval : public MemoryFiles {
  public:
    std::function<void()> before_remove;

    bool remove(const std::string &file) override {
        if (before_remove) before_remove();
        return MemoryFiles::remove(file);
    }
};

void the_read_only_flag_is_not_read_while_clearing_holds_the_store() {
    auto files = std::make_shared<PausedRemoval>();
    UserStore store("u", files);
    store.commit({word("a", "甲")});
    std::future<bool> reader;
    bool returned_during_clearing = true;
    files->before_remove = [&] {
        if (reader.valid()) return;
        std::promise<void> started;
        std::future<void> running = started.get_future();
        reader = std::async(std::launch::async, [&store, &started] {
            started.set_value();
            return store.read_only();
        });
        running.wait();
        returned_during_clearing = reader.wait_for(std::chrono::seconds(1)) == std::future_status::ready;
    };
    CHECK(store.clear());
    CHECK(reader.valid() && !reader.get());
    CHECK(!returned_during_clearing);
}

void the_real_file_system_round_trips() {
    namespace fs = std::filesystem;
    const std::string directory = "store_on_disk_" + std::to_string(getpid());
    fs::remove_all(directory);
    {
        UserStore store(directory + "/nested", system_files());
        CHECK(!store.read_only());
        CHECK(store.commit({word("a", "甲")}));
        CHECK(store.sync());
        CHECK(store.compact());
        CHECK(store.commit({word("b", "乙")}));
    }
    UserStore store(directory + "/nested", system_files());
    CHECK(words(store) == "a/甲/1;b/乙/1;");
    CHECK(fs::exists(directory + "/nested/snapshot.tsv"));
    std::string content;
    CHECK(system_files()->read(directory + "/nested/absent", content) == ReadResult::Missing);
    CHECK(system_files()->read(directory, content) == ReadResult::Failed);
    if (fs::exists("/dev/full")) {
        CHECK(!system_files()->write("/dev/full", "x"));
        CHECK(!system_files()->append("/dev/full", "x"));
    }
    fs::remove_all(directory);
}

} // namespace

int main() {
    a_failed_write_is_kept_in_memory_and_written_next_time();
    a_full_disk_leaves_the_old_snapshot_usable();
    a_newer_format_is_read_and_never_written();
    unreadable_data_is_left_alone();
    sync_reaches_the_journal();
    a_flush_arriving_after_clearing_brings_nothing_back();
    the_read_only_flag_is_not_read_while_clearing_holds_the_store();
    the_real_file_system_round_trips();
    return report();
}
