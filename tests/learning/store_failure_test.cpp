#include "store_support.h"

#include <filesystem>
#include <unistd.h>

using namespace store_test;

namespace {

void a_failed_write_is_kept_in_memory_and_written_next_time() {
    for (int torn : {0, 50, 99}) {
        auto files = memory();
        UserStore store("u", files);
        store.commit({word("a", "甲")});
        files->full = true;
        files->torn_percent = torn;
        CHECK(!store.commit({word("b", "乙")}));
        CHECK(!store.commit({word("c", "丙")}));
        CHECK(words(store) == "a/甲/1;b/乙/1;c/丙/1;");
        files->full = false;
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
    files->full = true;
    files->torn_percent = 50;
    CHECK(!store.compact());
    UserStore reloaded("u", files);
    CHECK(words(reloaded) == "a/甲/1;b/乙/1;");
}

void a_newer_format_is_read_and_never_written() {
    auto files = memory();
    files->files["u/snapshot.tsv"] =
        line("H\tmsime-userdata\t2\tsnapshot\t1") + line("meta\ta\t1") + line("teleport\tx") + line("E\t2");
    files->files["u/journal.tsv"] = line("H\tmsime-userdata\t2\tjournal") + line("2\tmeta\tb\t1");
    files->files["u/seeds/unknown.tsv"] = "keep";
    const auto before = files->files;
    UserStore store("u", files);
    CHECK(store.read_only());
    CHECK(store.report().newer_format);
    CHECK(store.state().meta("a") && store.state().meta("b"));
    CHECK(files->quarantined() == 2);
    CHECK(!store.commit({MetaRecord{"c", "1"}}));
    CHECK(store.state().meta("c") != nullptr);
    CHECK(!store.compact());
    CHECK(!store.compaction_due());
    for (const auto &file : before) CHECK(files->files[file.first] == file.second);
    CHECK(files->files.size() == before.size() + 2);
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
        files->files[name];
        files->unreadable.insert(name);
        const auto before = files->files;
        UserStore store("u", files);
        CHECK(store.read_only());
        CHECK(store.report().read_failed);
        CHECK(store.state().records().empty());
        CHECK(!store.commit({word("c", "丙")}));
        CHECK(!store.compact());
        CHECK(files->files == before);
    }
}

void sync_reaches_the_journal() {
    auto files = memory();
    UserStore store("u", files);
    store.commit({word("a", "甲")});
    files->synced.clear();
    CHECK(store.sync());
    CHECK(!files->synced.empty() && files->synced.front() == "u/journal.tsv");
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
    the_real_file_system_round_trips();
    return report();
}
