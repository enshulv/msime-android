#include "store_support.h"

#include <algorithm>

using namespace store_test;

namespace {

const std::string kBoth = "a/甲/1;b/乙/1;";

void a_journal_cut_at_any_byte_keeps_the_complete_lines() {
    auto files = memory();
    std::string after_one, after_two;
    size_t first_end = 0;
    {
        UserStore store("u", files);
        store.commit({word("a", "甲")});
        first_end = files->content("u/journal.tsv").size();
        after_one = everything(store);
        store.commit({word("b", "乙"), DeleteRecord{{DictionaryKind::Pinyin, "a", "甲"}, 1}});
        after_two = everything(store);
    }
    const std::string journal = files->content("u/journal.tsv");
    for (size_t cut = 0; cut <= journal.size(); ++cut) {
        auto torn = memory();
        torn->set("u/journal.tsv", journal.substr(0, cut));
        {
            UserStore store("u", torn);
            const std::string expected = cut >= journal.size() - 1 ? after_two
                                         : cut >= first_end - 1    ? after_one
                                                                   : std::string();
            CHECK(everything(store) == expected);
            CHECK(store.commit({word("c", "丙")}));
        }
        UserStore reloaded("u", torn);
        CHECK(reloaded.state().entry({DictionaryKind::Pinyin, "c", "丙"}) != nullptr);
        if (cut >= first_end - 1) CHECK(reloaded.state().records().size() >= 2);
    }
}

void prepare(UserStore &store) {
    store.commit({word("a", "甲")});
    store.compact();
    store.commit({word("b", "乙"), CountRecord{{DictionaryKind::Pinyin, "x"}, "a", "甲", 2}});
}

void compaction_stopped_at_any_step_loses_nothing() {
    auto seed = memory();
    std::string expected;
    {
        UserStore store("u", seed);
        prepare(store);
        store.compact();
        store.commit({word("c", "丙"), DeleteRecord{{DictionaryKind::Pinyin, "a", "甲"}, 1}});
        expected = everything(store);
    }
    bool finished = false;
    for (int step = 0; !finished && step < 40; ++step) {
        for (int torn : {0, 50, 100}) {
            auto files = copy_of(*seed);
            {
                UserStore store("u", files);
                files->reset_mutations();
                files->set_crash_at(step);
                files->set_torn_percent(torn);
                store.compact();
                finished = !files->crashed();
            }
            auto restarted = copy_of(*files);
            {
                UserStore store("u", restarted);
                CHECK(everything(store) == expected);
            }
            for (int second = 0; second < 12; ++second) {
                auto again = copy_of(*restarted);
                {
                    UserStore store("u", again);
                    again->reset_mutations();
                    again->set_crash_at(second);
                    again->set_torn_percent(torn);
                    store.compact();
                }
                auto final_files = copy_of(*again);
                UserStore store("u", final_files);
                CHECK(everything(store) == expected);
            }
        }
    }
    CHECK(finished);
}

void repeated_snapshot_failures_never_drop_the_rotated_journal() {
    auto files = memory();
    UserStore store("u", files);
    prepare(store);
    store.compact();
    for (const char *text : {"一", "二", "三"}) {
        store.commit({word(text, text)});
        const std::string expected = everything(store);
        files->set_full(true);
        files->set_torn_percent(50);
        CHECK(!store.compact());
        files->set_full(false);
        auto restarted = copy_of(*files);
        UserStore reloaded("u", restarted);
        CHECK(everything(reloaded) == expected);
    }
}

void a_half_written_snapshot_is_never_chosen() {
    auto files = memory();
    UserStore writer("u", files);
    prepare(writer);
    const std::string expected = everything(writer);
    files->set("u/snapshot.new.tsv", line("H\tmsime-userdata\t2\tsnapshot\t99") + line("meta\tghost\t1"));
    UserStore store("u", files);
    CHECK(everything(store) == expected);
}

std::shared_ptr<MemoryFiles> learned(bool with_snapshot) {
    auto files = memory();
    UserStore store("u", files);
    store.commit({word("pinned", "顶", 10000000), word("kept", "留", 3), word("gone", "删", 2),
                  PhraseRecord{"dz", "地址", 10, 1}});
    if (with_snapshot) CHECK(store.compact());
    for (int i = 0; i < 40; ++i) store.commit({word("k" + std::to_string(i), "词" + std::to_string(i), i + 1)});
    store.commit({DeleteRecord{{DictionaryKind::Pinyin, "gone", "删"}, 1}});
    return files;
}

std::string loaded(const MemoryFiles &files) {
    return everything(UserStore("u", copy_of(files)));
}

void nothing_more_is_lost_by_going_on(MemoryFiles &files) {
    auto restarted = copy_of(files);
    std::string expected;
    {
        UserStore store("u", restarted);
        CHECK(store.commit({word("after", "后")}));
        expected = everything(store);
        CHECK(store.compact());
    }
    CHECK(loaded(*restarted) == expected);
}

void a_compaction_cut_anywhere_keeps_every_word() {
    for (const bool with_snapshot : {false, true}) {
        const auto seed = learned(with_snapshot);
        const std::string expected = loaded(*seed);
        for (int torn = 0; torn < 100; ++torn) {
            bool stopped = true;
            for (int step = 0; stopped; ++step) {
                auto files = copy_of(*seed);
                {
                    UserStore store("u", files);
                    files->reset_mutations();
                    files->set_crash_at(step);
                    files->set_torn_percent(torn);
                    store.compact();
                    stopped = files->crashed();
                }
                CHECK(loaded(*files) == expected);
                nothing_more_is_lost_by_going_on(*files);
            }
        }
    }
}

void a_full_disk_during_compaction_keeps_every_word() {
    for (const bool with_snapshot : {false, true}) {
        const auto seed = learned(with_snapshot);
        const std::string expected = loaded(*seed);
        for (int torn = 0; torn < 100; ++torn) {
            auto files = copy_of(*seed);
            {
                UserStore store("u", files);
                files->set_full(true);
                files->set_torn_percent(torn);
                CHECK(!store.compact());
                files->set_full(false);
            }
            CHECK(loaded(*files) == expected);
            nothing_more_is_lost_by_going_on(*files);
        }
    }
}

void unfinished_snapshots_never_cost_a_journal_line() {
    const auto seed = learned(false);
    const std::string expected = loaded(*seed);
    for (const char *name : {"u/snapshot.tsv", "u/snapshot.prev.tsv", "u/snapshot.new.tsv"}) {
        auto files = copy_of(*seed);
        files->set(name, line("H\tmsime-userdata\t1\tsnapshot\t9999") + "meta\tcut");
        CHECK(loaded(*files) == expected);
    }
    auto files = copy_of(*seed);
    files->set("u/snapshot.tsv", line("H\tmsime-userdata\t1\tsnapshot\t9999") + line("meta\tsalvaged\t1"));
    files->set("u/snapshot.prev.tsv", line("H\tmsime-userdata\t1\tsnapshot\t9998") + line("meta\tolder\t1"));
    const UserStore store("u", files);
    CHECK(store.state().meta("salvaged") != nullptr);
    CHECK(store.state().meta("older") != nullptr);
    CHECK(store.state().entries().size() == 42);
}

void a_stale_unfinished_snapshot_does_not_bring_back_a_deleted_word() {
    auto files = memory();
    {
        UserStore store("u", files);
        CHECK(store.commit({word("gone", "删", 2), word("kept", "留", 3)}));
        CHECK(store.compact());
        CHECK(store.commit({DeleteRecord{{DictionaryKind::Pinyin, "gone", "删"}, 1}}));
        CHECK(store.compact());
    }
    std::string previous = files->content("u/snapshot.prev.tsv");
    CHECK(previous.size() > 1);
    previous.erase(previous.rfind('\n', previous.size() - 2) + 1);
    files->set("u/snapshot.prev.tsv", previous);
    files->erase("u/journal.prev.tsv");
    files->erase("u/journal.tsv");
    CHECK(words(UserStore("u", files)) == "kept/留/3;");
}

void unfinished_snapshots_are_laid_over_oldest_first() {
    auto files = memory();
    files->set("u/snapshot.tsv", line("H\tmsime-userdata\t2\tsnapshot\t9999") + line("meta\tfrom\tnewer"));
    files->set("u/snapshot.prev.tsv", line("H\tmsime-userdata\t2\tsnapshot\t9998") + line("meta\tfrom\tolder"));
    const UserStore store("u", files);
    CHECK(store.state().meta("from") && *store.state().meta("from") == "newer");
}

void a_complete_new_snapshot_stands_in_for_the_missing_one() {
    auto files = memory();
    files->set("u/snapshot.prev.tsv",
               line("H\tmsime-userdata\t2\tsnapshot\t1") + line("meta\tfrom\tprevious") + line("E\t1"));
    files->set("u/snapshot.new.tsv",
               line("H\tmsime-userdata\t2\tsnapshot\t2") + line("meta\tfrom\tnew") + line("E\t1"));
    UserStore store("u", files);
    CHECK(store.state().meta("from") && *store.state().meta("from") == "new");
    CHECK(files->has("u/snapshot.tsv"));
    CHECK(!files->has("u/snapshot.new.tsv"));
}

void lines_written_during_compaction_are_kept() {
    auto files = memory();
    std::string expected;
    {
        UserStore store("u", files);
        prepare(store);
        bool appended = false;
        files->set_during_write([&](const std::string &path) {
            if (path != "u/snapshot.new.tsv" || appended) return;
            appended = true;
            CHECK(store.commit({word("late", "迟")}));
        });
        CHECK(store.compact());
        files->set_during_write(nullptr);
        CHECK(appended);
        expected = everything(store);
    }
    UserStore store("u", files);
    CHECK(everything(store) == expected);
    CHECK(store.state().entry({DictionaryKind::Pinyin, "late", "迟"}) != nullptr);
}

void compaction_leaves_the_documented_files() {
    auto files = memory();
    UserStore store("u", files);
    store.commit({word("a", "甲")});
    CHECK(store.compact());
    CHECK(files->has("u/snapshot.tsv"));
    CHECK(files->has("u/journal.prev.tsv"));
    CHECK(!files->has("u/journal.tsv"));
    CHECK(!files->has("u/snapshot.new.tsv"));
    CHECK(!files->has("u/snapshot.prev.tsv"));
    store.commit({word("b", "乙")});
    CHECK(files->content("u/journal.tsv").rfind(line("H\tmsime-userdata\t2\tjournal"), 0) == 0);
    CHECK(store.compact());
    CHECK(files->has("u/snapshot.prev.tsv"));
    UserStore reloaded("u", files);
    CHECK(words(reloaded) == kBoth);
}

void compaction_is_due_past_one_mebibyte_of_journal() {
    auto files = memory();
    UserStore store("u", files);
    store.commit({word("a", "甲")});
    CHECK(!store.compaction_due());
    store.commit({MetaRecord{"big", std::string(UserStore::kCompactionBytes, 'x')}});
    CHECK(store.compaction_due());
    CHECK(store.compact());
    CHECK(!store.compaction_due());
    UserStore reloaded("u", files);
    CHECK(!reloaded.compaction_due());
    reloaded.commit({MetaRecord{"big", std::string(UserStore::kCompactionBytes, 'y')}});
    UserStore restarted("u", files);
    CHECK(restarted.compaction_due());
}

void a_damaged_snapshot_line_loses_only_itself() {
    auto files = memory();
    {
        UserStore store("u", files);
        store.commit({word("a", "甲"), word("b", "乙"), word("c", "丙")});
        store.compact();
    }
    std::string snapshot = files->content("u/snapshot.tsv");
    snapshot.replace(snapshot.find("乙"), 3, "己");
    files->set("u/snapshot.tsv", snapshot);
    const std::string damaged = snapshot;
    UserStore store("u", files);
    CHECK(words(store) == "a/甲/1;c/丙/1;");
    CHECK(store.report().skipped_lines == 1);
    CHECK(files->quarantined() == 1);
    CHECK(files->content("u/quarantine/" + files->list("u/quarantine")[0]) == damaged);
    UserStore again("u", files);
    CHECK(files->quarantined() == 1);
}

void a_snapshot_without_its_end_line_is_read_line_by_line() {
    auto files = memory();
    files->set("u/snapshot.tsv", line("H\tmsime-userdata\t2\tsnapshot\t5") + line("meta\ta\t1") + "meta\tb");
    UserStore store("u", files);
    CHECK(store.state().meta("a") != nullptr);
    CHECK(store.state().meta("b") == nullptr);
    CHECK(files->quarantined() == 1);
    store.commit({MetaRecord{"c", "1"}});
    CHECK(files->content("u/journal.tsv").find("\n6\tmeta") != std::string::npos);
}

void a_damaged_journal_line_does_not_stop_the_later_ones() {
    auto files = memory();
    {
        UserStore store("u", files);
        store.commit({word("a", "甲")});
        store.commit({word("b", "乙")});
        store.commit({word("c", "丙")});
    }
    std::string journal = files->content("u/journal.tsv");
    journal.replace(journal.find("乙"), 3, "己");
    files->set("u/journal.tsv", journal);
    UserStore store("u", files);
    CHECK(words(store) == "a/甲/1;c/丙/1;");
    CHECK(files->quarantined() == 1);
}

void sequence_numbers_carry_on_after_a_restart() {
    auto files = memory();
    {
        UserStore store("u", files);
        store.commit({word("a", "甲"), word("b", "乙")});
        store.commit({word("c", "丙")});
        store.commit({word("d", "丁")});
        store.commit({word("e", "戊")});
    }
    {
        UserStore store("u", files);
        store.commit({DeleteRecord{{DictionaryKind::Pinyin, "e", "戊"}, 1}});
        CHECK(store.compact());
    }
    UserStore store("u", files);
    CHECK(store.state().entry({DictionaryKind::Pinyin, "e", "戊"}) == nullptr);
    const auto forced = files->synced();
    CHECK(std::count(forced.begin(), forced.end(), "u/snapshot.new.tsv") > 0);
}

void seed_files_without_a_live_source_are_removed() {
    auto files = memory();
    {
        UserStore store("u", files);
        store.commit({SourceRecord{"kept", "n", "f", SourceStatus::Off, 1},
                      SourceRecord{"gone", "n", "f", SourceStatus::Deleted, 1}});
    }
    files->set("u/seeds/kept.tsv", "k");
    files->set("u/seeds/gone.tsv", "g");
    files->set("u/seeds/orphan.tsv", "o");
    UserStore store("u", files);
    CHECK(files->has("u/seeds/kept.tsv"));
    CHECK(!files->has("u/seeds/gone.tsv"));
    CHECK(!files->has("u/seeds/orphan.tsv"));
}

} // namespace

int main() {
    a_journal_cut_at_any_byte_keeps_the_complete_lines();
    compaction_stopped_at_any_step_loses_nothing();
    repeated_snapshot_failures_never_drop_the_rotated_journal();
    a_half_written_snapshot_is_never_chosen();
    a_compaction_cut_anywhere_keeps_every_word();
    a_full_disk_during_compaction_keeps_every_word();
    unfinished_snapshots_never_cost_a_journal_line();
    a_stale_unfinished_snapshot_does_not_bring_back_a_deleted_word();
    unfinished_snapshots_are_laid_over_oldest_first();
    a_complete_new_snapshot_stands_in_for_the_missing_one();
    lines_written_during_compaction_are_kept();
    compaction_leaves_the_documented_files();
    compaction_is_due_past_one_mebibyte_of_journal();
    a_damaged_snapshot_line_loses_only_itself();
    a_snapshot_without_its_end_line_is_read_line_by_line();
    a_damaged_journal_line_does_not_stop_the_later_ones();
    seed_files_without_a_live_source_are_removed();
    sequence_numbers_carry_on_after_a_restart();
    return report();
}
