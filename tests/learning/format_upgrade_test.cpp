#include "learning/line_format.h"
#include "msime/capi/dictionary.h"
#include "msime/learning/user_data.h"
#include "store_support.h"

#include <algorithm>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <limits>

using namespace store_test;

namespace {

const std::string kWrittenByMain = std::string(MSIME_FIXTURE_DIR) + "/main-store/";
constexpr int64_t kUpgradedAt = 1800000000;
const char *const kStoreFiles[] = {"snapshot.tsv", "journal.prev.tsv", "journal.tsv"};

std::string bytes_of(const std::string &path) {
    std::ifstream in(path, std::ios::binary);
    return {std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
}

std::shared_ptr<MemoryFiles> written_by_main() {
    auto files = memory();
    for (const char *name : kStoreFiles) {
        files->set(std::string("u/") + name, bytes_of(kWrittenByMain + name));
        CHECK(!files->content(std::string("u/") + name).empty());
    }
    return files;
}

LegacyCatalog catalog() {
    LegacyCatalog out;
    out.weight = [](msime::DictionaryKind kind, const std::string &key,
                    const std::string &text) -> std::optional<int64_t> {
        if (kind != msime::DictionaryKind::Pinyin) return std::nullopt;
        if (key == "shi'jie" && text == "世界") return 1000;
        if (key == "shi'jie" && text == "师姐") return 10;
        return std::nullopt;
    };
    out.top = [](msime::DictionaryKind, const std::string &key) -> int64_t { return key == "shi'jie" ? 1000 : 0; };
    out.pinyin_readings = [](const std::string &) { return std::vector<std::pair<std::string, int64_t>>(); };
    out.now = [] { return kUpgradedAt; };
    return out;
}

int64_t weight(UserData &data, const std::string &key, const std::string &text) {
    const msime::UserWord *found = data.words().find(msime::DictionaryKind::Pinyin, key, text);
    return found ? found->weight : -1;
}

void check_order_of_main(UserData &data) {
    CHECK(weight(data, "shi'jie", "视界") > weight(data, "shi'jie", "世界"));
    CHECK(weight(data, "shi'jie", "世界") > weight(data, "shi'jie", "师姐"));
    CHECK(weight(data, "shi'jie", "诗界") >= 10000 * kWeightUnit);
    CHECK(weight(data, "ni'hao", "拟好") >= 10000 * kWeightUnit);
    CHECK(weight(data, "ni'hao", "你好鸭") >= 10000 * kWeightUnit);
    CHECK(weight(data, "zz", "怪词") >= 10000 * kWeightUnit);
    CHECK(data.words().find(msime::DictionaryKind::Pinyin, "hao", "号") == nullptr);
    CHECK(data.phrases().phrases().size() == 1);
}

std::string snapshot_of(MemoryFiles &files) {
    return UserStore("u", copy_of(files)).encode_state();
}

bool originals_kept(MemoryFiles &files, const MemoryFiles &before) {
    for (const auto &file : before.contents()) {
        bool found = false;
        for (const auto &now : files.contents()) found = found || now.second.rfind(file.second, 0) == 0;
        if (!found) return false;
    }
    return true;
}

void words_written_by_main_keep_their_order() {
    auto files = written_by_main();
    const auto before = copy_of(*files);
    {
        auto data = UserData::open("u", files, catalog());
        check_order_of_main(*data);
    }
    CHECK(files->content("u/snapshot.tsv").rfind("H\tmsime-userdata\t2\tsnapshot\t", 0) == 0);
    CHECK(files->quarantined() == 3);
    CHECK(originals_kept(*files, *before));
}

void upgraded_records_say_what_they_are() {
    auto files = written_by_main();
    auto data = UserData::open("u", files, catalog());
    const msime::UserWord *known = data->words().find(msime::DictionaryKind::Pinyin, "shi'jie", "世界");
    CHECK(known && known->origin == Origin::Learned && known->dictionary_weight == 1000 * kWeightUnit);
    const msime::UserWord *own = data->words().find(msime::DictionaryKind::Pinyin, "zz", "怪词");
    CHECK(own && own->origin == Origin::Added);
    const msime::UserWord *phrase = data->words().find(msime::DictionaryKind::Pinyin, "ni'hao", "拟好");
    CHECK(phrase && phrase->origin == Origin::Added);
    CHECK(known && known->time == kUpgradedAt);
    CHECK(phrase && phrase->time == kUpgradedAt);
    const UserStore store("u", copy_of(*files));
    for (const auto &item : store.state().phrases()) CHECK(item.second.time == kUpgradedAt);
}

void an_upgraded_store_is_not_converted_again() {
    auto files = written_by_main();
    UserData::open("u", files, catalog());
    const std::string once = snapshot_of(*files);
    for (int i = 0; i < 3; ++i) UserData::open("u", files, catalog());
    CHECK(snapshot_of(*files) == once);
    {
        auto data = UserData::open("u", files, catalog());
        data->words().commit({word("a", "甲", 7)});
    }
    auto data = UserData::open("u", files, catalog());
    CHECK(weight(*data, "a", "甲") == 7);
    check_order_of_main(*data);
}

void a_journal_without_a_snapshot_is_converted() {
    auto files = memory();
    files->set("u/journal.tsv", bytes_of(kWrittenByMain + "journal.tsv"));
    auto data = UserData::open("u", files, catalog());
    CHECK(weight(*data, "shi'jie", "视界") >= 1000 * kWeightUnit);
    CHECK(weight(*data, "ni'hao", "拟好") >= 10000 * kWeightUnit);
}

bool starts_as(MemoryFiles &files, const std::map<std::string, std::string> &before) {
    for (const auto &file : before) {
        if (files.content(file.first).rfind(file.second, 0) != 0) return false;
    }
    return true;
}

LegacyCatalog missing_a_table() {
    LegacyCatalog out = catalog();
    out.tables_complete = [] { return false; };
    return out;
}

void until_the_dictionaries_are_there_the_old_words_wait() {
    for (const LegacyCatalog &partial : {LegacyCatalog{}, missing_a_table()}) {
        auto files = written_by_main();
        const auto before = files->contents();
        {
            auto data = UserData::open("u", files, partial);
            CHECK(weight(*data, "ni'hao", "拟好") == 3);
            CHECK(data->words().commit({word("a", "甲", 7)}));
            CHECK(!data->import_quick_phrases("nh\t你好"));
            CHECK(!data->export_snapshot("out.tsv"));
            CHECK(data->merge_snapshot("u/snapshot.tsv", "seeds") == -1);
        }
        CHECK(starts_as(*files, before));
        CHECK(files->contents().size() == before.size());
        {
            auto data = UserData::open("u", files, partial);
            CHECK(weight(*data, "a", "甲") == 7);
        }
        auto data = UserData::open("u", files, catalog());
        CHECK(weight(*data, "a", "甲") == 7);
        check_order_of_main(*data);
    }
}

std::shared_ptr<MemoryFiles> only_the_journal() {
    auto files = memory();
    files->set("u/journal.tsv", bytes_of(std::string(MSIME_FIXTURE_DIR) + "/main-schemes/journal.tsv"));
    CHECK(!files->content("u/journal.tsv").empty());
    return files;
}

void an_upgrade_stopped_at_any_step_ends_the_same_way() {
    for (const auto &seed : {written_by_main(), only_the_journal()}) {
        std::string expected;
        {
            auto files = copy_of(*seed);
            UserData::open("u", files, catalog());
            expected = snapshot_of(*files);
        }
        for (const int torn : {0, 5, 10, 25, 50, 75, 90, 99, 100}) {
            bool stopped = true;
            for (int step = 0; stopped; ++step) {
                auto files = copy_of(*seed);
                files->set_crash_at(step);
                files->set_torn_percent(torn);
                UserData::open("u", files, catalog());
                stopped = files->crashed();
                auto after = copy_of(*files);
                UserData::open("u", after, catalog());
                CHECK(snapshot_of(*after) == expected);
            }
        }
    }
}

void a_full_disk_keeps_every_word_for_the_next_start() {
    for (const auto &seed : {written_by_main(), only_the_journal()}) {
        std::string expected;
        {
            auto files = copy_of(*seed);
            UserData::open("u", files, catalog());
            expected = snapshot_of(*files);
        }
        for (const int torn : {0, 5, 10, 25, 50, 75, 90, 99}) {
            auto files = copy_of(*seed);
            files->set_full(true);
            files->set_torn_percent(torn);
            UserData::open("u", files, catalog());
            CHECK(starts_as(*files, seed->contents()));
            files->set_full(false);
            UserData::open("u", files, catalog());
            CHECK(snapshot_of(*files) == expected);
        }
    }
}

void the_copies_are_on_disk_before_the_upgrade_is_written() {
    auto files = written_by_main();
    UserData::open("u", files, catalog());
    size_t copies = 0;
    for (const std::string &path : files->synced()) {
        if (path == "u/snapshot.new.tsv") break;
        if (path.rfind("u/quarantine/", 0) == 0) ++copies;
    }
    CHECK(copies == 3);
}

void a_snapshot_lost_after_the_upgrade_is_taken_from_the_copy() {
    auto files = written_by_main();
    UserData::open("u", files, catalog());
    files->set("u/snapshot.tsv", files->content("u/snapshot.tsv").substr(0, 60));
    files->erase("u/snapshot.prev.tsv");
    files->erase("u/journal.prev.tsv");
    files->erase("u/journal.tsv");
    auto data = UserData::open("u", files, catalog());
    CHECK(weight(*data, "shi'jie", "世界") > 0);
    CHECK(weight(*data, "shi'jie", "师姐") > 0);
}

void lines_appended_after_the_upgrade_keep_their_weights() {
    auto files = memory();
    files->set("u/journal.tsv", bytes_of(kWrittenByMain + "journal.tsv") + line("H\tmsime-userdata\t2\tjournal") +
                                    line("99\tentry\tpinyin\ta\t甲\t7\t0\tadded\t0"));
    auto data = UserData::open("u", files, catalog());
    CHECK(weight(*data, "a", "甲") == 7);
    CHECK(weight(*data, "ni'hao", "拟好") >= 10000 * kWeightUnit);
}

void a_snapshot_in_the_old_format_is_not_merged() {
    auto files = memory();
    files->set("backup.tsv", bytes_of(kWrittenByMain + "snapshot.tsv"));
    auto data = UserData::open("u", files, catalog());
    CHECK(data->merge_snapshot("backup.tsv", "seeds") == -1);
    CHECK(data->words().find(msime::DictionaryKind::Pinyin, "shi'jie", "世界") == nullptr);
    CHECK(data->export_snapshot("out.tsv"));
    CHECK(files->content("out.tsv").rfind("H\tmsime-userdata\t2\tsnapshot\t", 0) == 0);
}

void a_torn_snapshot_is_converted_by_its_own_version() {
    for (const bool older : {true, false}) {
        auto files = memory();
        files->set("u/snapshot.tsv", line(std::string("H\tmsime-userdata\t") + (older ? "1" : "2") + "\tsnapshot\t1") +
                                         line("entry\tpinyin\tb\t乙\t3\t0\tadded\t0"));
        files->set("u/journal.tsv",
                   line("H\tmsime-userdata\t2\tjournal") + line("2\tentry\tpinyin\ta\t甲\t7\t0\tadded\t0"));
        auto data = UserData::open("u", files, catalog());
        CHECK(weight(*data, "a", "甲") == 7);
        CHECK(older ? weight(*data, "b", "乙") >= 10000 * kWeightUnit : weight(*data, "b", "乙") == 3);
    }
}

void pins_on_one_reading_keep_their_order() {
    auto files = memory();
    files->set("u/journal.tsv", line("H\tmsime-userdata\t1\tjournal") +
                                    line("1\tentry\tpinyin\tshi'jie\t师姐\t10000000\t0\tadded\t0") +
                                    line("2\tentry\tpinyin\tshi'jie\t世界\t10000000\t0\tadded\t0"));
    auto data = UserData::open("u", files, catalog());
    CHECK(weight(*data, "shi'jie", "世界") == (int64_t{1000000000000} + 1000 + 1) * kWeightUnit);
    CHECK(weight(*data, "shi'jie", "师姐") == (int64_t{1000000000000} + 10 + 1) * kWeightUnit);
}

std::string old_entry(int sequence, const std::string &key, const std::string &text, int count) {
    return line(std::to_string(sequence) + "\tentry\tpinyin\t" + key + '\t' + text + '\t' + std::to_string(count) +
                "\t0\tadded\t0");
}

void old_records_filed_under_one_word_count_their_most_picks() {
    LegacyCatalog table = catalog();
    table.weight = [](msime::DictionaryKind kind, const std::string &key,
                      const std::string &text) -> std::optional<int64_t> {
        if (kind == msime::DictionaryKind::Pinyin && key == "shi'jie" && (text == "世界" || text == "师姐")) return 10;
        return std::nullopt;
    };
    table.pinyin_readings = [](const std::string &text) {
        std::vector<std::pair<std::string, int64_t>> readings;
        if (text == "世界") readings.emplace_back("shi'jie", 10);
        return readings;
    };
    auto files = memory();
    files->set("u/journal.tsv", line("H\tmsime-userdata\t1\tjournal") + old_entry(1, "shi'jie", "世界", 3) +
                                    old_entry(2, "shi'jie", "师姐", 5) + old_entry(3, "sj", "世界", 7));
    auto data = UserData::open("u", files, table);
    CHECK(data->words().find(msime::DictionaryKind::Pinyin, "sj", "世界") == nullptr);
    CHECK(weight(*data, "shi'jie", "世界") > weight(*data, "shi'jie", "师姐"));
}

void old_and_new_sections_of_one_journal_are_read_by_their_own_version() {
    const std::string old_section = line("H\tmsime-userdata\t1\tjournal") + old_entry(1, "shi'jie", "世界", 3);
    const std::string new_header = line("H\tmsime-userdata\t2\tjournal");
    const std::string new_line = line("2\tentry\tpinyin\tshi'jie\t师姐\t700\t0\tadded\t9");
    for (const std::string &tail :
         {std::string(), new_header + new_line, new_header + new_line.substr(0, 20), new_header.substr(0, 10)}) {
        auto files = memory();
        files->set("u/journal.tsv", old_section + tail);
        auto data = UserData::open("u", files, catalog());
        CHECK(weight(*data, "shi'jie", "世界") >= 1000 * kWeightUnit);
        CHECK(weight(*data, "shi'jie", "师姐") == (tail == new_header + new_line ? 700 : -1));
    }
}

void the_extra_field_of_an_entry_is_read_as_one_of_three_weights() {
    const auto entry = [](int sequence, const std::string &text, const std::string &extra) {
        return line(std::to_string(sequence) + "\tentry\tzhuyin\tㄧˋ\t" + text + "\t900\t500\tlearned\t9" + extra);
    };
    auto files = memory();
    files->set("u/journal.tsv", line("H\tmsime-userdata\t2\tjournal") + entry(1, "易", "") + entry(2, "亦", "\t0") +
                                    entry(3, "益", "\t7") + entry(4, "意", "\t-1") + entry(5, "義", "\tx"));
    const UserStore store("u", files);
    const auto sentence = [&](const char *text) {
        const EntryRecord *found = store.state().entry({msime::DictionaryKind::Zhuyin, "ㄧˋ", text});
        return found ? std::optional<msime::SentenceWeight>(found->sentence) : std::nullopt;
    };
    CHECK(sentence("易") == msime::SentenceWeight{});
    CHECK(sentence("亦") == msime::SentenceWeight::from_dictionary());
    CHECK(sentence("益") == msime::SentenceWeight::before_pin(7));
    CHECK(!sentence("意") && !sentence("義"));
    CHECK(store.report().skipped_lines == 2);
    CHECK(files->quarantined() == 1);
}

void a_counted_record_is_never_written() {
    auto files = memory();
    files->set("u/journal.tsv", line("H\tmsime-userdata\t1\tjournal") + old_entry(1, "shi'jie", "世界", 3));
    UserStore store("u", files, UserStore::Upgrade{});
    const auto before = files->contents();
    const EntryRecord *counted = store.state().entry({msime::DictionaryKind::Pinyin, "shi'jie", "世界"});
    CHECK(counted && counted->counted);
    CHECK(!store.compact());
    CHECK(store.encode_state().empty());
    if (counted) CHECK(!store.commit({*counted}));
    CHECK(files->contents() == before);
}

void a_word_used_under_pinyin_while_waiting_keeps_both_filings() {
    LegacyCatalog table = catalog();
    table.weight = [](msime::DictionaryKind kind, const std::string &,
                      const std::string &text) -> std::optional<int64_t> {
        if (kind == msime::DictionaryKind::English && text == "head") return 100;
        return std::nullopt;
    };
    auto files = memory();
    files->set("u/journal.tsv", line("H\tmsime-userdata\t1\tjournal") + old_entry(1, "head", "head", 3) +
                                    old_entry(2, "nihon", "にほん", 2));
    const msime::learning::EntryId head{msime::DictionaryKind::Pinyin, "head", "head"};
    const msime::learning::EntryId japan{msime::DictionaryKind::Pinyin, "nihon", "にほん"};
    {
        auto data = UserData::open("u", files, {});
        CHECK(data->words().commit({EntryRecord{head, 40 * kWeightUnit, 0, Origin::Added, 6}}));
        CHECK(data->words().commit({EntryRecord{japan, 50 * kWeightUnit, 0, Origin::Added, 7}}));
    }
    auto data = UserData::open("u", files, table);
    const msime::UserWord *typed = data->words().find(head.kind, head.key, head.text);
    CHECK(typed && typed->weight == 40 * kWeightUnit);
    CHECK(data->words().find(msime::DictionaryKind::English, "head", "head") != nullptr);
    CHECK(data->words().find(japan.kind, japan.key, japan.text) != nullptr);
    CHECK(data->words().find(msime::DictionaryKind::Japanese, "にほん", "にほん") != nullptr);
}

void words_taken_out_while_waiting_stay_out_wherever_they_are_filed() {
    LegacyCatalog table = catalog();
    table.weight = [](msime::DictionaryKind kind, const std::string &, const std::string &) -> std::optional<int64_t> {
        if (kind == msime::DictionaryKind::Zhuyin || kind == msime::DictionaryKind::Wubi86) return 5;
        return std::nullopt;
    };
    auto files = memory();
    files->set("u/journal.tsv", line("H\tmsime-userdata\t1\tjournal") + old_entry(1, "ㄋㄧˇ ㄏㄠˇ", "你好", 3) +
                                    old_entry(2, "gg", "瑟", 3) + old_entry(3, "gg", "五瑟", 10000000));
    {
        auto data = UserData::open("u", files, {});
        CHECK(data->words().commit({DeleteRecord{{msime::DictionaryKind::Pinyin, "ㄋㄧˇ ㄏㄠˇ", "你好"}, 5}}));
        CHECK(data->words().commit({RemoveRecord{{msime::DictionaryKind::Pinyin, "gg", "瑟"}}}));
        CHECK(data->words().commit({DeleteRecord{{msime::DictionaryKind::Pinyin, "gg", "五瑟"}, 6}}));
    }
    for (int start = 0; start < 2; ++start) {
        auto data = UserData::open("u", files, table);
        const msime::UserDictionary &words = data->words();
        CHECK(words.deleted(msime::DictionaryKind::Zhuyin, "ㄋㄧˇ ㄏㄠˇ", "你好"));
        CHECK(words.deleted(msime::DictionaryKind::Wubi86, "gg", "五瑟"));
        const msime::UserWord *removed = words.find(msime::DictionaryKind::Wubi86, "gg", "瑟");
        CHECK(!removed && !words.deleted(msime::DictionaryKind::Wubi86, "gg", "瑟"));
    }
}

void pins_on_one_table_code_stack_in_text_order() {
    LegacyCatalog table = catalog();
    table.weight = [](msime::DictionaryKind kind, const std::string &key,
                      const std::string &) -> std::optional<int64_t> {
        if (kind == msime::DictionaryKind::Wubi86 && key == "gg") return 5;
        return std::nullopt;
    };
    table.top = [](msime::DictionaryKind, const std::string &) -> int64_t { return 50; };
    auto files = memory();
    files->set("u/journal.tsv", line("H\tmsime-userdata\t1\tjournal") + old_entry(1, "gg", "王", 10000000) +
                                    old_entry(2, "gg", "五", 10000000));
    auto data = UserData::open("u", files, table);
    const msime::UserWord *first = data->words().find(msime::DictionaryKind::Wubi86, "gg", "五");
    const msime::UserWord *second = data->words().find(msime::DictionaryKind::Wubi86, "gg", "王");
    CHECK(first && second && first->weight == 52 * kWeightUnit && second->weight == 51 * kWeightUnit);
}

void a_pinned_word_is_listed_only_when_the_user_made_it() {
    LegacyCatalog tables = catalog();
    tables.listed_under_longer_key = [](msime::DictionaryKind, const std::string &, const std::string &text) {
        return text == "版";
    };
    auto files = memory();
    files->set("u/journal.tsv", line("H\tmsime-userdata\t1\tjournal") +
                                    line("1\tentry\tpinyin\tㄅ\t版\t10000000\t0\tadded\t0") +
                                    line("2\tentry\tpinyin\tㄅ\t鿃\t10000000\t0\tadded\t0"));
    auto data = UserData::open("u", files, tables);
    const msime::UserWord *built_in = data->words().find(msime::DictionaryKind::Zhuyin, "ㄅ", "版");
    const msime::UserWord *made = data->words().find(msime::DictionaryKind::Zhuyin, "ㄅ", "鿃");
    CHECK(built_in && built_in->origin == Origin::Learned && built_in->sentence.pinned());
    CHECK(made && made->origin == Origin::Added);
}

void a_waiting_store_is_never_compacted() {
    auto files = written_by_main();
    const auto before = files->contents();
    UserStore store("u", files, UserStore::Upgrade{});
    CHECK(store.report().upgrade_pending);
    CHECK(!store.compact());
    CHECK(starts_as(*files, before));
    CHECK(files->contents().size() == before.size());
}

void the_last_thing_done_while_waiting_wins() {
    auto files = memory();
    files->set("u/journal.tsv", line("H\tmsime-userdata\t1\tjournal") +
                                    line("1\tentry\tpinyin\tshi'jie\t世界\t10000000\t0\tadded\t0") +
                                    line("2\tentry\tpinyin\tshi'jie\t师姐\t3\t0\tadded\t0") +
                                    line("3\tentry\tpinyin\tgg\t五\t3\t0\tadded\t0"));
    LegacyCatalog tables = catalog();
    tables.weight = [](msime::DictionaryKind kind, const std::string &key,
                       const std::string &text) -> std::optional<int64_t> {
        if (kind == msime::DictionaryKind::Wubi86 && key == "gg") return 5;
        if (kind != msime::DictionaryKind::Pinyin || key != "shi'jie") return std::nullopt;
        return text == "世界" ? 1000 : 10;
    };
    {
        auto data = UserData::open("u", files, {});
        CHECK(data->words().commit({DeleteRecord{{msime::DictionaryKind::Pinyin, "gg", "五"}, 5}}));
        CHECK(data->words().commit({EntryRecord{{msime::DictionaryKind::Pinyin, "shi'jie", "师姐"},
                                                (kPinWhileWaitingUnits + 2) * kWeightUnit,
                                                0,
                                                Origin::Learned,
                                                6,
                                                msime::SentenceWeight::before_pin(3)}}));
        const msime::UserWord *pinned = data->words().find(msime::DictionaryKind::Pinyin, "shi'jie", "世界");
        CHECK(pinned && pinned->sentence.pinned());
        CHECK(data->words().commit({EntryRecord{{msime::DictionaryKind::Pinyin, "shi'jie", "世界"},
                                                (kPinWhileWaitingUnits + 1) * kWeightUnit,
                                                0,
                                                Origin::Learned,
                                                7,
                                                pinned ? pinned->sentence : msime::SentenceWeight{}}}));
    }
    auto data = UserData::open("u", files, tables);
    CHECK(data->words().deleted(msime::DictionaryKind::Wubi86, "gg", "五"));
    CHECK(weight(*data, "shi'jie", "师姐") > weight(*data, "shi'jie", "世界"));
    CHECK(weight(*data, "shi'jie", "世界") > int64_t{1000000000000} * kWeightUnit);
}

void words_deleted_while_waiting_can_be_added_back() {
    const msime::learning::EntryId own{msime::DictionaryKind::Pinyin, "ce'shi", "测试词"};
    const msime::learning::EntryId shipped{msime::DictionaryKind::Pinyin, "shi'jie", "世界"};
    for (const msime::learning::EntryId &id : {own, shipped}) {
        auto files = memory();
        files->set("u/journal.tsv", line("H\tmsime-userdata\t1\tjournal") + line("1\tentry\tpinyin\t" + id.key + "\t" +
                                                                                 id.text + "\t10000000\t0\tadded\t0"));
        {
            auto data = UserData::open("u", files, {});
            CHECK(data->words().commit({DeleteRecord{id, 5}}));
            CHECK(data->words().commit({EntryRecord{id, 40 * kWeightUnit, 0, Origin::Added, 6}}));
        }
        auto data = UserData::open("u", files, catalog());
        const msime::UserWord *back = data->words().find(id.kind, id.key, id.text);
        CHECK(back && !back->deleted && back->weight == 40 * kWeightUnit);
    }
}

void wubi_and_english_words_keep_the_dictionary_weight_however_often_picked() {
    LegacyCatalog tables = catalog();
    tables.weight = [](msime::DictionaryKind kind, const std::string &key,
                       const std::string &) -> std::optional<int64_t> {
        if (kind == msime::DictionaryKind::Wubi86 && key == "gg") return 5;
        if (kind == msime::DictionaryKind::English && key == "hello") return 6;
        return std::nullopt;
    };
    auto files = memory();
    files->set("u/journal.tsv", line("H\tmsime-userdata\t1\tjournal") +
                                    line("1\tentry\tpinyin\tgg\t五\t30\t0\tadded\t0") +
                                    line("2\tentry\tpinyin\thello\thello\t40\t0\tadded\t0"));
    auto data = UserData::open("u", files, tables);
    const msime::UserWord *wubi = data->words().find(msime::DictionaryKind::Wubi86, "gg", "五");
    const msime::UserWord *english = data->words().find(msime::DictionaryKind::English, "hello", "hello");
    CHECK(wubi && wubi->weight == 5 * kWeightUnit);
    CHECK(english && english->weight == 6 * kWeightUnit);
}

constexpr int kNineKey = 2;

struct Method {
    int scheme;
    int mode;
};

MsimeSession *opened(const std::string &dict, const std::string &user_data) {
    MsimeSession *s = msime_create();
    CHECK(msime_init(s, (dict + "/pinyin.msd").c_str(), (dict + "/english.msd").c_str(), user_data.c_str()) == 1);
    CHECK(msime_load_wubi_dict(s, (dict + "/wubi86.msd").c_str()) == 1);
    CHECK(msime_load_zhuyin_dict(s, (dict + "/zhuyin.msd").c_str()) == 1);
    return s;
}

std::vector<std::string> candidates_of(MsimeSession *s, const Method &method, const std::string &keys) {
    msime_clear(s);
    msime_set_scheme(s, method.scheme);
    msime_set_mode(s, method.mode);
    for (const char ch : keys) {
        if (ch == ' ') {
            msime_space(s);
        } else {
            msime_input_letter(s, ch);
        }
    }
    std::vector<std::string> out;
    for (int i = 0; i < msime_candidate_count(s) && out.size() < 9; ++i) {
        const std::string text = msime_candidate_text(s, i);
        if (std::find(out.begin(), out.end(), text) == out.end()) out.push_back(text);
    }
    return out;
}

size_t place(const std::vector<std::string> &list, const std::string &text) {
    for (size_t i = 0; i < list.size(); ++i) {
        if (list[i] == text) return i;
    }
    return list.size();
}

void the_engine_keeps_the_order_main_showed(const std::string &dict) {
    namespace fs = std::filesystem;
    fs::remove_all("main_userdata");
    fs::create_directories("main_userdata");
    for (const char *name : kStoreFiles) fs::copy_file(kWrittenByMain + name, fs::path("main_userdata") / name);
    MsimeSession *s = opened(dict, "main_userdata");
    const auto shijie = candidates_of(s, {0, 0}, "shijie");
    CHECK(place(shijie, "视界") == 0);
    CHECK(place(shijie, "世界") == 1);
    const auto nihao = candidates_of(s, {0, 0}, "nihao");
    CHECK(place(nihao, "拟好") < place(nihao, "你好鸭"));
    CHECK(place(nihao, "拟好") < nihao.size());
    const auto unlisted = candidates_of(s, {0, 0}, "zz");
    CHECK(place(unlisted, "怪词") < unlisted.size());
    msime_destroy(s);
    fs::remove_all("main_userdata");
}

void every_input_method_shows_what_main_showed(const std::string &dict) {
    namespace fs = std::filesystem;
    fs::remove_all("schemes_userdata");
    fs::remove_all("fresh_userdata");
    fs::create_directories("schemes_userdata");
    fs::copy_file(std::string(MSIME_FIXTURE_DIR) + "/main-schemes/journal.tsv", "schemes_userdata/journal.tsv");
    MsimeSession *upgraded = opened(dict, "schemes_userdata");
    MsimeSession *fresh = opened(dict, "fresh_userdata");

    const auto show = [&](const Method &method, const std::string &keys) {
        const auto after = candidates_of(upgraded, method, keys);
        std::printf("%d/%d %s:", method.scheme, method.mode, keys.c_str());
        for (const auto &text : after) std::printf(" %s", text.c_str());
        std::printf("\n%d/%d %s fresh:", method.scheme, method.mode, keys.c_str());
        for (const auto &text : candidates_of(fresh, method, keys)) std::printf(" %s", text.c_str());
        std::printf("\n");
        return after;
    };
    const auto leads = [&](const Method &method, const std::string &keys, const std::vector<std::string> &head) {
        const auto list = show(method, keys);
        for (size_t i = 0; i < head.size(); ++i) CHECK(place(list, head[i]) == i);
    };
    const auto unchanged = [&](const Method &method, const std::string &keys) {
        CHECK(show(method, keys) == candidates_of(fresh, method, keys));
    };
    const Method quanpin{0, 0}, shuangpin{1, 0}, wubi{3, 0}, zhuyin{4, 0}, english{0, 1}, japanese{0, 2};
    leads(quanpin, "shijie", {"师姐", "视界", "世界"});
    leads(quanpin, "nihao", {"泥蒿"});
    leads(shuangpin, "uijp", {"师姐", "视界", "世界"});
    leads(shuangpin, "vswf", {"中温", "中文"});
    leads(zhuyin, "su3", {"鑈", "抳"});
    leads(zhuyin, "18 ", {"八年", "吧"});
    leads(zhuyin, "u4", {"易", "亦"});
    CHECK(show(zhuyin, "su3a87").front().rfind("鑈", 0) != 0);
    CHECK(show(zhuyin, "u4su3cl3").front().rfind("易", 0) != 0);
    leads(wubi, "ggn", {"瑟"});
    leads(wubi, "yyn", {"访"});
    leads(wubi, "wqf", {"釜"});
    unchanged(wubi, "ggi");
    unchanged(japanese, "nihon");
    unchanged(japanese, "sakura");
    unchanged(english, "he");
    unchanged(english, "wor");
    leads(english, "head", {"head"});
    CHECK(msime_user_word_count(upgraded) == 0);

    msime_destroy(upgraded);
    msime_destroy(fresh);

    const UserStore store("schemes_userdata", system_files());
    const auto recorded = [&](msime::DictionaryKind kind, const std::string &key, const std::string &text) {
        return store.state().entry({kind, key, text}) != nullptr;
    };
    using Kind = msime::DictionaryKind;
    CHECK(recorded(Kind::Wubi86, "ggn", "瑟"));
    CHECK(recorded(Kind::Wubi86, "ggi", "环"));
    const EntryRecord *counted = store.state().entry({Kind::Wubi86, "ggi", "环"});
    CHECK(counted && counted->weight == counted->dictionary_weight);
    CHECK(recorded(Kind::Zhuyin, "ㄋㄧˇ", "抳"));
    CHECK(recorded(Kind::English, "head", "head"));
    CHECK(recorded(Kind::Japanese, "にほん", "ニホン"));
    CHECK(!recorded(Kind::Pinyin, "ggn", "瑟"));
    CHECK(!recorded(Kind::Pinyin, "nihon", "ニホン"));
    const EntryRecord *short_pin = store.state().entry({Kind::Zhuyin, "ㄅㄚ", "八年"});
    CHECK(short_pin && short_pin->origin == Origin::Learned && short_pin->sentence.pinned());
    CHECK(short_pin && short_pin->weight > int64_t{1000000000000} * kWeightUnit);
    fs::remove_all("schemes_userdata");
    fs::remove_all("fresh_userdata");
}

std::vector<std::string> shown_for(MsimeSession *s, const Method &method, const std::string &keys) {
    msime_clear(s);
    msime_set_scheme(s, method.scheme);
    msime_set_mode(s, method.mode);
    for (const char ch : keys) {
        if (method.scheme == kNineKey) {
            msime_input_digit(s, ch);
        } else {
            msime_input_letter(s, ch);
        }
    }
    std::vector<std::string> out;
    for (int i = 0; i < msime_candidate_count(s) && out.size() < 60; ++i) {
        const std::string text = msime_candidate_text(s, i);
        if (std::find(out.begin(), out.end(), text) == out.end()) out.push_back(text);
    }
    return out;
}

size_t rank_in(const std::vector<std::string> &list, const std::string &word) {
    const size_t at = place(list, word);
    return at == list.size() ? 0 : at + 1;
}

struct Shown {
    std::string name;
    Method method;
    std::string keys;
    std::string word;
    size_t by_main = 0;
};

std::vector<Shown> ranks_main_showed() {
    std::ifstream table(std::string(MSIME_FIXTURE_DIR) + "/main-pins/ranks.txt", std::ios::binary);
    std::vector<Shown> out;
    Shown row;
    while (table >> row.name >> row.method.scheme >> row.method.mode >> row.keys >> row.word >> row.by_main) {
        out.push_back(row);
    }
    return out;
}

void pins_stay_where_main_showed_them(const std::string &dict) {
    namespace fs = std::filesystem;
    fs::remove_all("pins_userdata");
    fs::remove_all("unpinned_userdata");
    fs::create_directories("pins_userdata");
    fs::copy_file(std::string(MSIME_FIXTURE_DIR) + "/main-pins/journal.tsv", "pins_userdata/journal.tsv");
    MsimeSession *upgraded = opened(dict, "pins_userdata");
    MsimeSession *fresh = opened(dict, "unpinned_userdata");
    const std::vector<Shown> rows = ranks_main_showed();
    CHECK(rows.size() == 25);
    std::vector<std::string> pinned;
    for (const Shown &row : rows) pinned.push_back(row.word);
    for (int i = 0; i < msime_user_word_count(upgraded); ++i) {
        CHECK(place(pinned, msime_user_word_text(upgraded, i)) == pinned.size());
    }
    for (const Shown &row : rows) {
        if (row.name == "zhuyin") {
            CHECK(shown_for(upgraded, row.method, row.keys).empty());
            CHECK(place(candidates_of(upgraded, row.method, row.keys + " "), row.word) == 0);
            continue;
        }
        const auto list = shown_for(upgraded, row.method, row.keys);
        const size_t now = rank_in(list, row.word);
        const size_t before = rank_in(shown_for(fresh, row.method, row.keys), row.word);
        std::printf("pin %s %s %s: main %zu upgraded %zu fresh %zu\n", row.name.c_str(), row.keys.c_str(),
                    row.word.c_str(), row.by_main, now, before);
        if (row.name == "wubi" || row.name == "english") {
            CHECK(now == before);
            continue;
        }
        CHECK(now > 0);
        const bool only_pins_ahead =
            std::all_of(list.begin(), list.begin() + static_cast<std::ptrdiff_t>(now ? now - 1 : 0),
                        [&](const std::string &ahead) { return place(pinned, ahead) < pinned.size(); });
        CHECK(now <= row.by_main || only_pins_ahead);
    }
    msime_destroy(upgraded);
    msime_destroy(fresh);
    fs::remove_all("pins_userdata");
    fs::remove_all("unpinned_userdata");
}

void a_pin_stays_above_the_common_characters_of_the_typed_syllable(const std::string &dict) {
    namespace fs = std::filesystem;
    fs::remove_all("led_userdata");
    fs::create_directories("led_userdata");
    fs::copy_file(std::string(MSIME_FIXTURE_DIR) + "/main-pins/journal.tsv", "led_userdata/journal.tsv");
    MsimeSession *upgraded = opened(dict, "led_userdata");
    size_t checked = 0;
    for (const Shown &row : ranks_main_showed()) {
        if (row.name != "nine" || row.keys != "96") continue;
        CHECK(place(shown_for(upgraded, row.method, row.keys), row.word) == 0);
        ++checked;
    }
    CHECK(checked == 1);
    msime_destroy(upgraded);
    fs::remove_all("led_userdata");
}

void zhuyin_sentences_ignore_the_picks_the_old_version_counted(const std::string &dict) {
    namespace fs = std::filesystem;
    fs::remove_all("picked_userdata");
    fs::remove_all("unpicked_userdata");
    fs::create_directories("picked_userdata");
    const std::pair<const char *, const char *> picked[] = {
        {"ㄋㄧˇ", "抳"}, {"ㄋㄧˇ", "旎"}, {"ㄨㄛˇ", "婐"}, {"ㄕˋ", "弒"},     {"ㄕˋ", "柿"},   {"ㄉㄜ˙", "底"},
        {"ㄊㄚ", "塌"},  {"ㄊㄚ", "鉈"},  {"ㄏㄠˇ", "郝"}, {"ㄅㄨˋ", "怖"},   {"ㄅㄨˋ", "佈"}, {"ㄧ", "漪"},
        {"ㄧ", "伊"},    {"ㄗㄞˋ", "載"}, {"ㄧㄡˇ", "酉"}, {"ㄧㄡˇ", "莠"},   {"ㄇㄚ˙", "嘛"}, {"ㄌㄞˊ", "萊"},
        {"ㄌㄞˊ", "淶"}, {"ㄑㄩˋ", "闃"}, {"ㄎㄢˋ", "瞰"}, {"ㄐㄧㄢˋ", "諫"}, {"ㄌㄜ˙", "肋"},
    };
    std::string journal = line("H\tmsime-userdata\t1\tjournal");
    int sequence = 0;
    for (const auto &item : picked) journal += old_entry(++sequence, item.first, item.second, 5);
    std::ofstream("picked_userdata/journal.tsv", std::ios::binary) << journal;
    MsimeSession *upgraded = opened(dict, "picked_userdata");
    MsimeSession *fresh = opened(dict, "unpicked_userdata");
    const Method zhuyin{4, 0};
    CHECK(candidates_of(upgraded, zhuyin, "su3").front() == "抳");
    std::ifstream in(std::string(MSIME_FIXTURE_DIR) + "/pin-sentences/zhuyin.txt", std::ios::binary);
    size_t sentences = 0;
    for (std::string keys; std::getline(in, keys); ++sentences) {
        const auto after = candidates_of(upgraded, zhuyin, keys);
        const auto before = candidates_of(fresh, zhuyin, keys);
        CHECK(!after.empty() && !before.empty());
        if (after.empty() || before.empty() || after.front() == before.front()) continue;
        std::printf("sentence %zu: %s instead of %s\n", sentences, after.front().c_str(), before.front().c_str());
        ++g_failures;
    }
    CHECK(sentences == 40);
    msime_destroy(upgraded);
    msime_destroy(fresh);
    fs::remove_all("picked_userdata");
    fs::remove_all("unpicked_userdata");
}

std::vector<std::string> sentence_keys() {
    std::ifstream in(std::string(MSIME_FIXTURE_DIR) + "/pin-sentences/quanpin.txt", std::ios::binary);
    std::vector<std::string> out;
    for (std::string keys; in >> keys;) out.push_back(keys);
    return out;
}

const std::pair<const char *, const char *> kCommonCharacters[] = {
    {"ta", "她"}, {"zuo", "做"},   {"zai", "再"}, {"shi", "事"},  {"de", "地"},
    {"na", "哪"}, {"xiang", "像"}, {"zhi", "值"}, {"yong", "用"}, {"qi", "其"}};

std::vector<std::string> first_choices(MsimeSession *s) {
    std::vector<std::string> out;
    for (const std::string &keys : sentence_keys()) {
        const auto list = shown_for(s, Method{0, 0}, keys);
        out.push_back(list.empty() ? std::string() : list.front());
    }
    return out;
}

void pins_do_not_bend_sentences(const std::string &dict) {
    namespace fs = std::filesystem;
    for (const char *folder : {"plain_userdata", "pinned_userdata", "carried_userdata"}) fs::remove_all(folder);
    MsimeSession *plain = opened(dict, "plain_userdata");
    const std::vector<std::string> expected = first_choices(plain);
    CHECK(expected.size() == 40);
    msime_destroy(plain);

    MsimeSession *pinned = opened(dict, "pinned_userdata");
    std::string journal = line("H\tmsime-userdata\t1\tjournal");
    int sequence = 0;
    for (const auto &[keys, word] : kCommonCharacters) {
        CHECK(!shown_for(pinned, Method{0, 0}, keys).empty());
        CHECK(msime_pin_candidate(pinned, word) == 1);
        CHECK(shown_for(pinned, Method{0, 0}, keys).front() == word);
        journal +=
            line(std::to_string(++sequence) + "\tentry\tpinyin\t" + keys + "\t" + word + "\t10000000\t0\tadded\t0");
    }
    shown_for(pinned, Method{0, 0}, "shi");
    CHECK(msime_pin_candidate(pinned, "使") == 1);
    const auto reordered = shown_for(pinned, Method{0, 0}, "shi");
    CHECK(reordered.front() == "使");
    msime_select(pinned, static_cast<int>(place(reordered, "事")));
    CHECK(shown_for(pinned, Method{0, 0}, "shi").front() == "事");
    msime_save_user_dictionary(pinned);
    msime_destroy(pinned);
    fs::create_directories("carried_userdata");
    std::ofstream("carried_userdata/journal.tsv", std::ios::binary) << journal;

    for (const char *folder : {"pinned_userdata", "carried_userdata"}) {
        MsimeSession *s = opened(dict, folder);
        for (const auto &[keys, word] : kCommonCharacters) CHECK(shown_for(s, Method{0, 0}, keys).front() == word);
        const std::vector<std::string> now = first_choices(s);
        for (size_t i = 0; i < expected.size(); ++i) {
            if (now[i] != expected[i]) std::printf("%s %s: %s\n", folder, expected[i].c_str(), now[i].c_str());
            CHECK(now[i] == expected[i]);
        }
        msime_destroy(s);
    }
    for (const char *folder : {"plain_userdata", "pinned_userdata", "carried_userdata"}) fs::remove_all(folder);
}

const std::pair<const char *, std::pair<const char *, int>> kOldRows[] = {
    {"=msime", {"Msime", 1}},    {"=github", {"GitHub", 3}}, {"msime", {"Msime", 10000000}},
    {"wo'men'q", {"我们去", 2}}, {"dz", {"我的地址", 1}},    {"ceshi", {"不成词", 1}},
    {"shi'jie", {"世界", 3}},    {"gs", {"Google", 4}},      {"jd", {"JD", 1}}};

std::vector<std::string> words_of(MemoryFiles &files) {
    std::vector<std::string> out;
    const UserStore store("u", copy_of(files));
    for (const auto &item : store.state().entries()) {
        EntryRecord entry = item.second;
        entry.time = 0;
        out.push_back(encode_record(entry));
    }
    std::sort(out.begin(), out.end());
    return out;
}

void both_ways_in_end_with_the_same_words() {
    std::string content;
    std::string journal = line("H\tmsime-userdata\t1\tjournal");
    int sequence = 0;
    for (const auto &[key, rest] : kOldRows) {
        const auto &[text, count] = rest;
        content += std::string(key) + '\t' + text + '\t' + std::to_string(count) + '\n';
        journal += line(std::to_string(++sequence) + "\tentry\tpinyin\t" + key + "\t" + text + "\t" +
                        std::to_string(count) + "\t0\tadded\t0");
    }

    auto from_file = memory();
    from_file->set("user_dict.tsv", content);
    CHECK(UserData::open("u", from_file, catalog())->import_user_dictionary("user_dict.tsv", catalog()));

    auto from_snapshot = memory();
    from_snapshot->set("u/journal.tsv", journal);
    UserData::open("u", from_snapshot, catalog());

    const std::vector<std::string> imported = words_of(*from_file);
    const std::vector<std::string> upgraded = words_of(*from_snapshot);
    for (const std::string &word : imported) std::printf("file     %s\n", word.c_str());
    for (const std::string &word : upgraded) std::printf("snapshot %s\n", word.c_str());
    CHECK(imported.size() == 9);
    CHECK(imported == upgraded);
}

constexpr int kPinyinTab = 0;
constexpr int kEnglishTab = 4;

struct OldRow {
    const char *key;
    const char *text;
    int count;
    const char *typed;
    int mode;
    int tab;
    bool exported;
};

const OldRow kRowsOfTheOldFile[] = {
    {"ni'hao", "你好", 3, "nihao", 0, -1, false},
    {"=msime", "Msime", 1, "msi", 1, kEnglishTab, true},
    {"msime", "Msime", 10000000, "msime", 0, kPinyinTab, true},
    {"jd", "JD", 1, "jd", 0, kPinyinTab, true},
    {"gs", "Google", 10, "gs", 0, kPinyinTab, true},
    {"dz", "我的地址", 900, "dz", 0, kPinyinTab, true},
    {"wo'men'q", "我们蛐", 2, "womenq", 0, kPinyinTab, true},
    {"ceshi", "不成词", 900, nullptr, 0, kPinyinTab, true},
    {"wd", "我的 2 号", 1, "wd", 0, kPinyinTab, true},
    {"ni'hao", "泥", 1, "nihao", 0, kPinyinTab, false},
    {"shi", "世界", 900, "shijie", 0, -1, false},
};

bool offered(MsimeSession *s, const Method &method, const std::string &keys, const std::string &text) {
    msime_clear(s);
    msime_set_scheme(s, method.scheme);
    msime_set_mode(s, method.mode);
    for (const char ch : keys) msime_input_letter(s, ch);
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return true;
    }
    return false;
}

void every_kind_of_old_row_is_still_there(const std::string &dict) {
    namespace fs = std::filesystem;
    fs::remove_all("kept_rows_userdata");
    fs::remove("kept_rows.tsv.migrated");
    {
        std::ofstream old_file("kept_rows.tsv", std::ios::binary);
        for (const OldRow &row : kRowsOfTheOldFile)
            old_file << row.key << '\t' << row.text << '\t' << row.count << '\n';
    }
    MsimeSession *s = opened(dict, "kept_rows_userdata");
    CHECK(msime_import_user_dictionary(s, "kept_rows.tsv") == 1);
    CHECK(msime_unimported_user_lines(s) == 0);
    for (const OldRow &row : kRowsOfTheOldFile) {
        const bool typed = !row.typed || offered(s, Method{0, row.mode}, row.typed, row.text);
        const bool listed =
            row.tab < 0 ||
            std::string(msime_dictionary_browse(s, row.tab, "", 0, 200)).find(row.text) != std::string::npos;
        const bool exported =
            !row.exported || std::string(msime_dictionary_export(s, row.tab)).find(row.text) != std::string::npos;
        if (!typed || !listed || !exported) {
            std::printf("%s %s: typed %d listed %d exported %d\n", row.key, row.text, typed, listed, exported);
        }
        CHECK(typed);
        CHECK(listed);
        CHECK(exported);
    }
    msime_destroy(s);
    fs::remove_all("kept_rows_userdata");
    fs::remove("kept_rows.tsv.migrated");
}

void a_missing_table_keeps_the_engine_waiting(const std::string &dict) {
    namespace fs = std::filesystem;
    fs::remove_all("partial_dict");
    fs::remove_all("partial_userdata");
    fs::create_directories("partial_dict");
    fs::create_directories("partial_userdata");
    for (const char *name : {"pinyin.msd", "english.msd"}) {
        fs::create_symlink(fs::absolute(dict) / name, std::string("partial_dict/") + name);
    }
    const std::string written = bytes_of(std::string(MSIME_FIXTURE_DIR) + "/main-pins/journal.tsv");
    std::ofstream("partial_userdata/journal.tsv", std::ios::binary) << written;
    MsimeSession *s = msime_create();
    CHECK(msime_init(s, "partial_dict/pinyin.msd", "partial_dict/english.msd", "partial_userdata") == 1);
    msime_destroy(s);
    CHECK(bytes_of("partial_userdata/journal.tsv") == written);
    CHECK(!fs::exists("partial_userdata/snapshot.tsv"));
    fs::remove_all("partial_dict");
    fs::remove_all("partial_userdata");
}

} // namespace

int main(int argc, char **argv) {
    words_written_by_main_keep_their_order();
    upgraded_records_say_what_they_are();
    an_upgraded_store_is_not_converted_again();
    a_journal_without_a_snapshot_is_converted();
    until_the_dictionaries_are_there_the_old_words_wait();
    wubi_and_english_words_keep_the_dictionary_weight_however_often_picked();
    a_torn_snapshot_is_converted_by_its_own_version();
    pins_on_one_reading_keep_their_order();
    old_records_filed_under_one_word_count_their_most_picks();
    pins_on_one_table_code_stack_in_text_order();
    old_and_new_sections_of_one_journal_are_read_by_their_own_version();
    a_counted_record_is_never_written();
    the_extra_field_of_an_entry_is_read_as_one_of_three_weights();
    a_word_used_under_pinyin_while_waiting_keeps_both_filings();
    words_taken_out_while_waiting_stay_out_wherever_they_are_filed();
    a_pinned_word_is_listed_only_when_the_user_made_it();
    a_waiting_store_is_never_compacted();
    the_last_thing_done_while_waiting_wins();
    words_deleted_while_waiting_can_be_added_back();
    an_upgrade_stopped_at_any_step_ends_the_same_way();
    a_full_disk_keeps_every_word_for_the_next_start();
    the_copies_are_on_disk_before_the_upgrade_is_written();
    a_snapshot_lost_after_the_upgrade_is_taken_from_the_copy();
    lines_appended_after_the_upgrade_keep_their_weights();
    a_snapshot_in_the_old_format_is_not_merged();
    both_ways_in_end_with_the_same_words();
    every_kind_of_old_row_is_still_there(argc > 1 ? argv[1] : "../../app/src/main/assets/dict");
    the_engine_keeps_the_order_main_showed(argc > 1 ? argv[1] : "../../app/src/main/assets/dict");
    every_input_method_shows_what_main_showed(argc > 1 ? argv[1] : "../../app/src/main/assets/dict");
    pins_stay_where_main_showed_them(argc > 1 ? argv[1] : "../../app/src/main/assets/dict");
    a_pin_stays_above_the_common_characters_of_the_typed_syllable(argc > 1 ? argv[1]
                                                                           : "../../app/src/main/assets/dict");
    zhuyin_sentences_ignore_the_picks_the_old_version_counted(argc > 1 ? argv[1] : "../../app/src/main/assets/dict");
    pins_do_not_bend_sentences(argc > 1 ? argv[1] : "../../app/src/main/assets/dict");
    a_missing_table_keeps_the_engine_waiting(argc > 1 ? argv[1] : "../../app/src/main/assets/dict");
    return report();
}
