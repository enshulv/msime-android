#include "msime/learning/user_data.h"
#include "store_support.h"

using namespace store_test;

namespace {

class StuckFiles : public MemoryFiles {
  public:
    std::string stuck;
    std::string unreadable;

    ReadResult read(const std::string &path, std::string &content) override {
        return path == unreadable ? ReadResult::Failed : MemoryFiles::read(path, content);
    }

    bool remove(const std::string &path) override { return path != stuck && MemoryFiles::remove(path); }
};

std::shared_ptr<StuckFiles> learned() {
    auto files = std::make_shared<StuckFiles>();
    UserStore store("u", files);
    store.commit({word("a", "甲")});
    store.compact();
    store.commit({word("b", "乙")});
    return files;
}

void a_file_left_behind_is_removed_at_the_next_start() {
    for (const char *stuck : {"u/snapshot.tsv", "u/journal.tsv"}) {
        auto files = learned();
        files->stuck = stuck;
        UserStore store("u", files);
        CHECK(!store.clear());
        CHECK(words(store).empty());
        CHECK(files->has(stuck));
        files->stuck.clear();
        UserStore reopened("u", files);
        CHECK(words(reopened).empty());
        CHECK(!reopened.read_only());
        CHECK(!files->has("u/snapshot.tsv"));
        CHECK(reopened.commit({word("c", "丙")}));
        UserStore again("u", files);
        CHECK(words(again) == "c/丙/1;");
    }
}

void nothing_is_recorded_or_read_back_until_the_file_is_gone() {
    auto files = learned();
    files->stuck = "u/journal.tsv";
    UserStore store("u", files);
    CHECK(!store.clear());
    CHECK(store.read_only());
    CHECK(!store.commit({word("c", "丙")}));
    UserStore reopened("u", files);
    CHECK(words(reopened).empty());
    CHECK(reopened.read_only());
    CHECK(!reopened.commit({word("d", "丁")}));
    files->stuck.clear();
    CHECK(reopened.clear());
    CHECK(!reopened.read_only());
    UserStore again("u", files);
    CHECK(words(again).empty());
    CHECK(files->contents().empty());
}

void a_marker_that_cannot_be_read_removes_nothing() {
    auto files = learned();
    const auto before = files->contents();
    files->unreadable = "u/clear.pending";
    {
        UserStore store("u", files);
        CHECK(store.read_only());
    }
    CHECK(files->contents() == before);
    files->unreadable.clear();
    UserStore again("u", files);
    CHECK(words(again) == "a/甲/1;b/乙/1;");
}

void a_backup_is_not_restored_while_a_clear_is_unfinished() {
    auto files = learned();
    {
        auto backup = UserData::open("b", files, {});
        backup->words().commit({word("c", "丙")});
        CHECK(backup->export_snapshot("backup.tsv"));
    }
    files->stuck = "u/journal.tsv";
    {
        UserStore store("u", files);
        CHECK(!store.clear());
    }
    {
        auto data = UserData::open("u", files, {});
        CHECK(data->merge_snapshot("backup.tsv", "none") == -1);
    }
    files->stuck.clear();
    {
        auto data = UserData::open("u", files, {});
        CHECK(data->merge_snapshot("backup.tsv", "none") >= 0);
    }
    UserStore again("u", files);
    CHECK(words(again).find("c/丙/") != std::string::npos);
    CHECK(words(again).find("a/甲/") == std::string::npos);
}

} // namespace

int main() {
    a_marker_that_cannot_be_read_removes_nothing();
    a_backup_is_not_restored_while_a_clear_is_unfinished();
    a_file_left_behind_is_removed_at_the_next_start();
    nothing_is_recorded_or_read_back_until_the_file_is_gone();
    return report();
}
