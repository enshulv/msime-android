#include "msime/learning/user_data.h"
#include "msime/learning/user_import.h"
#include "store_support.h"

#include <fstream>
#include <sstream>

using namespace store_test;

namespace {

constexpr msime::DictionaryKind kPinyin = msime::DictionaryKind::Pinyin;
constexpr msime::DictionaryKind kWubi = msime::DictionaryKind::Wubi86;
constexpr msime::DictionaryKind kEnglish = msime::DictionaryKind::English;

std::string handed_over;

std::string golden(const char *name) {
    std::ifstream in(handed_over + name, std::ios::binary);
    CHECK(in.good());
    std::ostringstream content;
    content << in.rdbuf();
    return content.str();
}

LegacyCatalog catalog() {
    LegacyCatalog out;
    out.weight = [](msime::DictionaryKind kind, const std::string &key,
                    const std::string &text) -> std::optional<int64_t> {
        if (kind != kPinyin || key != "gong'shi") return std::nullopt;
        if (text == "公式") return 900;
        if (text == "公示") return 500;
        return std::nullopt;
    };
    out.top = [](msime::DictionaryKind, const std::string &) -> int64_t { return 900; };
    out.pinyin_readings = [](const std::string &) { return std::vector<std::pair<std::string, int64_t>>{}; };
    out.now = [] { return int64_t{1}; };
    return out;
}

std::shared_ptr<UserData> upgraded(const std::shared_ptr<MemoryFiles> &files) {
    for (const char *name : {"words.snapshot", "phrases.snapshot", "common.snapshot"})
        files->files[name] = golden(name);
    files->files["user_dict.tsv"] = golden("words.tsv");
    return UserData::open("u", files, catalog());
}

int bring_over(UserData &data) {
    CHECK(data.import_user_dictionary("user_dict.tsv", catalog()));
    int changes = 0;
    for (const char *name : {"words.snapshot", "phrases.snapshot", "common.snapshot"}) {
        const int merged = data.merge_snapshot(name, "none");
        CHECK(merged >= 0);
        changes += merged;
    }
    return changes;
}

void every_record_of_the_old_data_arrives_once() {
    auto files = memory();
    auto data = upgraded(files);
    CHECK(bring_over(*data) == 6);

    const msime::UserWord *first = data->words().find(kPinyin, "gong'shi", "公式");
    const msime::UserWord *second = data->words().find(kPinyin, "gong'shi", "公示");
    CHECK(first && second && first->weight > second->weight);
    CHECK(data->words().deleted(kPinyin, "ni'hao", "泥蒿"));
    CHECK(data->words().find(kWubi, "ggtt", "自造"));
    CHECK(data->words().find(kEnglish, "msime", "Msime"));
    CHECK(data->words().fixed_position({kPinyin, "gongshi"}, "gong'shi", "工时") == 2);
    CHECK(data->phrases().phrases().size() == 2);
    CHECK(bring_over(*data) == 0);
}

void a_word_list_imported_earlier_does_not_shut_out_the_next_one() {
    auto files = memory();
    files->files["user_dict.tsv"] = "ni'hao\t\xe6\xb3\xa5\xe8\x92\xbf\t10000\n";
    files->files["second.tsv"] = "ni'hao\t\xe6\xb3\xa5\xe5\x9a\x8e\t10000000\n";
    auto data = UserData::open("u", files, catalog());
    CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
    CHECK(data->import_user_dictionary("second.tsv", catalog()));
    CHECK(data->words().find(kPinyin, "ni'hao", "\xe6\xb3\xa5\xe5\x9a\x8e"));
}

void what_the_user_did_after_upgrading_is_not_overwritten() {
    auto files = memory();
    auto data = upgraded(files);
    constexpr int64_t kAfterUpgrade = 1800000000;
    data->words().commit(
        {EntryRecord{{kPinyin, "ni'hao", "泥蒿"}, 7 * kWeightUnit, 0, Origin::Added, kAfterUpgrade},
         EntryRecord{{kPinyin, "gong'shi", "公示"}, 3 * kWeightUnit, 0, Origin::Learned, kAfterUpgrade},
         FixRecord{{kPinyin, "gongshi"}, "gong'shi", "共识", 2}});
    bring_over(*data);

    CHECK(!data->words().deleted(kPinyin, "ni'hao", "泥蒿"));
    const msime::UserWord *kept = data->words().find(kPinyin, "gong'shi", "公示");
    CHECK(kept && kept->weight == 3 * kWeightUnit);
    CHECK(data->words().fixed_position({kPinyin, "gongshi"}, "gong'shi", "共识") == 2);
    CHECK(data->words().fixed_position({kPinyin, "gongshi"}, "gong'shi", "工时") == 0);
}

constexpr const char *kStaged[] = {"user_dict.tsv", "words.snapshot", "phrases.snapshot", "common.snapshot"};

void staging_leaves_the_user_data_alone_and_committing_brings_everything_over() {
    auto files = memory();
    auto data = upgraded(files);
    msime::learning::UserImport incoming(data, catalog(), files);
    for (const char *name : kStaged) CHECK(incoming.stage(name) == 0);
    CHECK(!data->words().find(kPinyin, "gong'shi", "公式"));
    CHECK(data->phrases().phrases().size() == 0);

    for (const char *name : kStaged) CHECK(incoming.commit(name) >= 0);

    const msime::UserWord *first = data->words().find(kPinyin, "gong'shi", "公式");
    const msime::UserWord *second = data->words().find(kPinyin, "gong'shi", "公示");
    CHECK(first && second && first->weight > second->weight);
    CHECK(data->words().deleted(kPinyin, "ni'hao", "泥蒿"));
    CHECK(data->words().find(kWubi, "ggtt", "自造"));
    CHECK(data->words().fixed_position({kPinyin, "gongshi"}, "gong'shi", "工时") == 2);
    CHECK(data->phrases().phrases().size() == 2);
    const uint64_t settled = data->words().revision();
    for (const char *name : kStaged) CHECK(incoming.stage(name) == 0 && incoming.commit(name) >= 0);
    CHECK(data->words().revision() == settled);
}

void a_staged_import_does_not_overwrite_what_the_user_did_after_upgrading() {
    auto files = memory();
    auto data = upgraded(files);
    constexpr int64_t kAfterUpgrade = 1800000000;
    data->words().commit({DeleteRecord{{kPinyin, "gong'shi", "公式"}, kAfterUpgrade},
                          EntryRecord{{kPinyin, "ni'hao", "泥蒿"}, 7 * kWeightUnit, 0, Origin::Added, kAfterUpgrade},
                          FixRecord{{kPinyin, "gongshi"}, "gong'shi", "共识", 2}});
    msime::learning::UserImport incoming(data, catalog(), files);
    for (const char *name : kStaged) CHECK(incoming.stage(name) == 0 && incoming.commit(name) >= 0);

    CHECK(data->words().deleted(kPinyin, "gong'shi", "公式"));
    CHECK(!data->words().deleted(kPinyin, "ni'hao", "泥蒿"));
    CHECK(data->words().fixed_position({kPinyin, "gongshi"}, "gong'shi", "共识") == 2);
    CHECK(data->words().fixed_position({kPinyin, "gongshi"}, "gong'shi", "工时") == 0);
}

void a_staged_list_counts_the_lines_it_cannot_place_and_an_unstaged_file_is_refused() {
    auto files = memory();
    files->files["odd.tsv"] = "zz\t\xe4\xb9\xb1\t10\ngong'shi\t\xe5\x85\xac\xe5\xbc\x8f\t10\n";
    auto data = UserData::open("u", files, catalog());
    msime::learning::UserImport incoming(data, catalog(), files);
    CHECK(incoming.commit("odd.tsv") < 0);
    CHECK(incoming.stage("missing.snapshot") < 0);
    CHECK(incoming.stage("odd.tsv") == 1);
    CHECK(incoming.commit("odd.tsv") == 0);
    CHECK(data->words().find(kPinyin, "gong'shi", "公式"));
}

void a_ranked_word_the_tables_lack_is_counted_and_kept_out_while_a_broken_line_counts_once() {
    auto files = memory();
    files->files["ranked.tsv"] = "qqqq\t\xe4\xb9\xb1\t10000000\nwqvb\t\t10000000\n";
    auto data = UserData::open("u", files, catalog());
    msime::learning::UserImport incoming(data, catalog(), files);
    CHECK(incoming.stage("ranked.tsv") == 2);
    CHECK(incoming.commit("ranked.tsv") == 0);
    CHECK(!data->words().find(kPinyin, "qqqq", "\xe4\xb9\xb1"));
}

void a_built_in_word_is_listed_only_when_the_user_added_it_by_hand() {
    for (const Origin origin : {Origin::Added, Origin::Edited}) {
        auto files = memory();
        files->files["w.tsv"] = "gong'shi\t\xe5\x85\xac\xe5\xbc\x8f\t10000000\n";
        CHECK(UserData::open("other", files, catalog())
                  ->words()
                  .commit({EntryRecord{{kPinyin, "gong'shi", "公式"}, 10000 * kWeightUnit, 0, origin, 0}}));
        CHECK(UserData::open("other", files, catalog())->export_snapshot("w.snapshot"));
        auto data = UserData::open("u", files, catalog());
        msime::learning::UserImport incoming(data, catalog(), files);
        CHECK(incoming.stage("w.tsv") == 0 && incoming.stage("w.snapshot") == 0);
        CHECK(incoming.commit("w.tsv") == 0);
        const int64_t placed = data->words().find(kPinyin, "gong'shi", "公式")->weight;

        CHECK(incoming.commit("w.snapshot") == (origin == Origin::Added ? 1 : 0));

        CHECK(data->words().size() == (origin == Origin::Added ? 0u : 1u));
        CHECK(data->words().find(kPinyin, "gong'shi", "公式")->weight == placed);
    }
}

void persisting_syncs_the_journal_and_writes_what_a_failed_commit_left_behind() {
    auto files = memory();
    files->files["w.tsv"] = "gong'shi\t\xe5\x85\xac\xe5\xbc\x8f\t10\n";
    auto data = UserData::open("u", files, catalog());
    msime::learning::UserImport incoming(data, catalog(), files);
    CHECK(incoming.stage("w.tsv") == 0);

    files->full = true;
    CHECK(incoming.commit("w.tsv") < 0);
    incoming.commit("w.tsv");
    CHECK(!incoming.persist());

    files->full = false;
    files->synced.clear();
    CHECK(incoming.persist());
    CHECK(!files->synced.empty());
    CHECK(UserData::open("u", files, catalog())->words().find(kPinyin, "gong'shi", "公式"));
}

void a_word_added_by_hand_and_typed_since_is_still_listed() {
    auto files = memory();
    CHECK(UserData::open("other", files, catalog())
              ->words()
              .commit({EntryRecord{{kPinyin, "gong'shi", "公式"}, 10000 * kWeightUnit, 0, Origin::Edited, 0}}));
    CHECK(UserData::open("other", files, catalog())->export_snapshot("w.snapshot"));
    auto data = UserData::open("u", files, catalog());
    data->words().commit({EntryRecord{{kPinyin, "gong'shi", "公式"}, 3 * kWeightUnit, 0, Origin::Learned, 1800000000}});
    msime::learning::UserImport incoming(data, catalog(), files);
    CHECK(incoming.stage("w.snapshot") == 0 && incoming.commit("w.snapshot") >= 0);

    const msime::UserWord *word = data->words().find(kPinyin, "gong'shi", "公式");
    CHECK(data->words().size() == 1u && word && word->weight == 3 * kWeightUnit);
}

void picked_words_keep_their_old_order_against_the_dictionary() {
    auto files = memory();
    files->files["ranked.tsv"] = "gong'shi\t公示\t10000002\ngong'shi\t自造\t10000001\n"
                                 "gong'shi\t公式\t10000000\n";
    auto data = UserData::open("u", files, catalog());
    msime::learning::UserImport incoming(data, catalog(), files);
    CHECK(incoming.stage("ranked.tsv") == 0);
    CHECK(incoming.commit("ranked.tsv") >= 0);

    const msime::UserWord *first = data->words().find(kPinyin, "gong'shi", "公示");
    const msime::UserWord *second = data->words().find(kPinyin, "gong'shi", "自造");
    const msime::UserWord *third = data->words().find(kPinyin, "gong'shi", "公式");
    CHECK(first && second && third);
    CHECK(first->weight > second->weight && second->weight > third->weight);
    CHECK(third->weight >= (int64_t{1000000000000} + 901) * msime::learning::kWeightUnit);
}

} // namespace

int main(int argc, char **argv) {
    CHECK(argc > 1);
    handed_over = std::string(argv[1]) + "/../../../test/resources/golden/upgrade/";
    every_record_of_the_old_data_arrives_once();
    what_the_user_did_after_upgrading_is_not_overwritten();
    a_word_list_imported_earlier_does_not_shut_out_the_next_one();
    staging_leaves_the_user_data_alone_and_committing_brings_everything_over();
    a_staged_import_does_not_overwrite_what_the_user_did_after_upgrading();
    a_staged_list_counts_the_lines_it_cannot_place_and_an_unstaged_file_is_refused();
    a_built_in_word_is_listed_only_when_the_user_added_it_by_hand();
    persisting_syncs_the_journal_and_writes_what_a_failed_commit_left_behind();
    a_word_added_by_hand_and_typed_since_is_still_listed();
    picked_words_keep_their_old_order_against_the_dictionary();
    a_ranked_word_the_tables_lack_is_counted_and_kept_out_while_a_broken_line_counts_once();
    return report();
}
