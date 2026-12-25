#include "store_support.h"

using namespace store_test;

namespace {

const Context kContext{DictionaryKind::Pinyin, "gongshi"};

std::vector<Record> one_of_each() {
    const std::string awkward = "a\tb\\c\nd\re\x1e"
                                "f\\t";
    return {
        EntryRecord{
            {DictionaryKind::WubiNewCentury, awkward, "水杉🌲"}, 9000000000000000000LL, -1, Origin::Temporary, 7},
        DeleteRecord{{DictionaryKind::Zhuyin, "ㄋㄧˇ", awkward}, 8},
        CountRecord{kContext, "gong'shi", "工时", 2},
        FixRecord{kContext, "gong'shi", "公示", 2},
        PhraseRecord{"a-b 1", awkward, 10, 9},
        PhraseRemoveRecord{"nh", "bye", 11},
        SourceRecord{"sogou-1", awkward, "scel", SourceStatus::Off, 12},
        SlotRecord{"english", "hel", "2"},
        OrderRecord{"date", "rq", "3,1,2"},
        RecentRecord{{DictionaryKind::Pinyin, "64426"}, "ni'hao", "你好"},
        PersonalRecord{"ni'hao", "你好", 4},
        MetaRecord{"migrated", "1"},
    };
}

void every_record_survives_a_restart() {
    auto files = memory();
    std::string written;
    {
        UserStore store("u", files);
        CHECK(store.commit(one_of_each()));
        written = everything(store);
    }
    UserStore store("u", files);
    CHECK(everything(store) == written);
    CHECK(store.report().skipped_lines == 0);
    CHECK(store.state().records().size() == one_of_each().size());
    CHECK(store.state().entry({DictionaryKind::WubiNewCentury,
                               "a\tb\\c\nd\re\x1e"
                               "f\\t",
                               "水杉🌲"}) != nullptr);

    CHECK(store.compact());
    UserStore compacted("u", files);
    CHECK(everything(compacted) == written);
    CHECK(compacted.report().skipped_lines == 0);
}

void the_bytes_follow_the_documented_lines() {
    CHECK(crc32_of("123456789") == 0xCBF43926u);
    auto files = memory();
    UserStore store("u", files);
    CHECK(store.commit({word("ni'hao", "a\tb\\c\nd\re\x1e", 3)}));
    CHECK(store.commit({CountRecord{kContext, "k", "t", 1}, MetaRecord{"n", "v"}}));
    const std::string header = line("H\tmsime-userdata\t1\tjournal");
    const std::string first = line("1\tentry\tpinyin\tni'hao\ta\\tb\\\\c\\nd\\re\\s\t3\t0\tadded\t100");
    const std::string second = line("2\tcount\tpinyin\tgongshi\tk\tt\t1\x1emeta\tn\tv");
    CHECK(files->files["u/journal.tsv"] == header + first + second);

    CHECK(store.compact());
    CHECK(files->files["u/snapshot.tsv"] == line("H\tmsime-userdata\t1\tsnapshot\t2") +
                                                line("entry\tpinyin\tni'hao\ta\\tb\\\\c\\nd\\re\\s\t3\t0\tadded\t100") +
                                                line("count\tpinyin\tgongshi\tk\tt\t1") + line("meta\tn\tv") +
                                                line("E\t3"));
}

void unknown_and_malformed_records_are_skipped() {
    auto files = memory();
    files->files["u/journal.tsv"] = line("H\tmsime-userdata\t1\tjournal") + line("1\thologram\tx") +
                                    line("2\tentry\tklingon\tk\tt\t1\t0\tadded\t1") +
                                    line("3\tentry\tpinyin\tk\tt\tmany\t0\tadded\t1") + line("4\tmeta\tonly-name") +
                                    line("x\tmeta\ta\tb") + line("5\tmeta\tbad\\qescape\tb") +
                                    line("6\tmeta\tgood\tyes");
    UserStore store("u", files);
    CHECK(store.state().records().size() == 1);
    CHECK(store.state().meta("good") && *store.state().meta("good") == "yes");
    CHECK(store.report().skipped_lines == 6);
    CHECK(files->quarantined() == 1);
}

void records_change_state_as_documented() {
    auto files = memory();
    UserStore store("u", files);
    const EntryId id{DictionaryKind::Pinyin, "gong'shi", "工时"};
    const EntryId other{DictionaryKind::Wubi86, "gong'shi", "工时"};
    const Context wubi{DictionaryKind::Wubi86, "gongshi"};
    const auto &state = store.state();

    store.commit({word("gong'shi", "工时", 5), CountRecord{kContext, id.key, id.text, 2},
                  CountRecord{wubi, other.key, other.text, 2}, FixRecord{kContext, id.key, id.text, 3}});
    CHECK(state.entry(id) && state.entry(id)->weight == 5);
    CHECK(state.entry(other) == nullptr);
    CHECK(state.count(kContext, id.key, id.text) == 2);
    CHECK(state.fixed_position(kContext, id.key, id.text) == 3);

    store.commit({DeleteRecord{id, 1}});
    CHECK(state.entry(id) == nullptr);
    CHECK(state.deleted(id));
    CHECK(!state.deleted(other));
    CHECK(state.count(kContext, id.key, id.text) == 0);
    CHECK(state.fixed_position(kContext, id.key, id.text) == 0);
    CHECK(state.count(wubi, other.key, other.text) == 2);

    store.commit({word("gong'shi", "工时", 6)});
    CHECK(!state.deleted(id));
    CHECK(state.entry(id)->weight == 6);

    store.commit({CountRecord{kContext, id.key, id.text, 1}, FixRecord{kContext, id.key, id.text, 1}});
    store.commit({RemoveRecord{id}});
    CHECK(state.entry(id) == nullptr);
    CHECK(!state.deleted(id));
    CHECK(state.count(kContext, id.key, id.text) == 0);
    CHECK(state.fixed_position(kContext, id.key, id.text) == 0);
    store.commit({DeleteRecord{id, 2}});
    store.commit({RemoveRecord{id}});
    CHECK(!state.deleted(id));

    store.commit({CountRecord{kContext, "k", "t", 3}});
    store.commit({CountRecord{kContext, "k", "t", 0}});
    CHECK(state.count(kContext, "k", "t") == 0);

    store.commit({FixRecord{kContext, "a", "甲", 2}});
    store.commit({FixRecord{kContext, "b", "乙", 2}});
    CHECK(state.fixed_position(kContext, "a", "甲") == 0);
    CHECK(state.fixed_position(kContext, "b", "乙") == 2);
    store.commit({FixRecord{kContext, "b", "乙", 4}});
    CHECK(state.fixed_position(kContext, "b", "乙") == 4);
    store.commit({FixRecord{kContext, "b", "乙", 0}});
    CHECK(state.fixed_position(kContext, "b", "乙") == 0);

    store.commit({PhraseRecord{"nh", "你好", 10, 1}, PhraseRecord{"zz", "走走", 10, 1}});
    store.commit({PhraseRecord{"nh", "你好", 20, 2}});
    CHECK(state.phrases().size() == 2);
    CHECK(state.phrases().begin()->second.text == "你好");
    CHECK(state.phrases().begin()->second.weight == 20);
    store.commit({PhraseRemoveRecord{"nh", "你好", 3}});
    CHECK(state.phrases().size() == 1);
    store.commit({PhraseRecord{"nh", "你好", 10, 4}});
    CHECK(state.phrases().size() == 2);
}

void entries_keep_the_order_they_were_first_written_in() {
    auto files = memory();
    UserStore store("u", files);
    store.commit({word("a", "甲")});
    store.commit({word("b", "乙")});
    store.commit({word("a", "甲", 9)});
    CHECK(words(store) == "a/甲/9;b/乙/1;");
    CHECK(store.compact());
    UserStore reloaded("u", files);
    CHECK(words(reloaded) == "a/甲/9;b/乙/1;");
}

void a_line_applied_twice_changes_nothing() {
    auto files = memory();
    std::string once;
    {
        UserStore store("u", files);
        store.commit(one_of_each());
        store.commit({RemoveRecord{{DictionaryKind::Pinyin, "x", "y"}}});
        once = everything(store);
    }
    const std::string journal = files->files["u/journal.tsv"];
    files->files["u/journal.tsv"] = journal + journal.substr(journal.find('\n') + 1);
    UserStore store("u", files);
    CHECK(everything(store) == once);
    CHECK(store.report().skipped_lines == 0);
}

} // namespace

int main() {
    every_record_survives_a_restart();
    the_bytes_follow_the_documented_lines();
    unknown_and_malformed_records_are_skipped();
    records_change_state_as_documented();
    entries_keep_the_order_they_were_first_written_in();
    a_line_applied_twice_changes_nothing();
    return report();
}
