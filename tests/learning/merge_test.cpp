#include "msime/learning/user_data.h"
#include "store_support.h"

using namespace store_test;

namespace {

constexpr msime::DictionaryKind kPinyin = msime::DictionaryKind::Pinyin;

EntryRecord word(const char *text, int64_t units, Origin origin, int64_t time) {
    return {{kPinyin, "ci", text}, units * kWeightUnit, 0, origin, time};
}

int64_t units(UserData &data, const char *text) {
    const msime::UserWord *found = data.words().find(kPinyin, "ci", text);
    if (!found) return 0;
    return found->deleted ? -1 : found->weight / kWeightUnit;
}

void the_newer_side_wins_and_formal_words_beat_temporary_ones() {
    auto files = memory();
    auto backup = UserData::open("b", files, {});
    backup->words().commit({word("甲", 1, Origin::Added, 100), word("乙", 2, Origin::Added, 300),
                            word("丙", 3, Origin::Added, 100), word("丁", 4, Origin::Added, 100),
                            word("戊", 5, Origin::Added, 200)});
    CHECK(backup->export_snapshot("backup.tsv"));

    auto local = UserData::open("u", files, {});
    local->words().commit({DeleteRecord{{kPinyin, "ci", "甲"}, 200}, DeleteRecord{{kPinyin, "ci", "乙"}, 200},
                           word("丁", 40, Origin::Temporary, 900), word("戊", 50, Origin::Added, 200)});
    CHECK(local->merge_snapshot("backup.tsv", "none") == 3);
    CHECK(units(*local, "甲") == -1);
    CHECK(units(*local, "乙") == 2);
    CHECK(units(*local, "丙") == 3);
    CHECK(units(*local, "丁") == 4);
    CHECK(units(*local, "戊") == 50);
    CHECK(local->merge_snapshot("backup.tsv", "none") == 0);
}

void local_places_and_counts_are_kept() {
    auto files = memory();
    const Context context{kPinyin, "ci"};
    auto backup = UserData::open("b", files, {});
    backup->words().commit({FixRecord{context, "ci", "甲", 2}, CountRecord{context, "ci", "乙", 5}});
    CHECK(backup->export_snapshot("backup.tsv"));
    auto local = UserData::open("u", files, {});
    local->words().commit({FixRecord{context, "ci", "丙", 2}, CountRecord{context, "ci", "乙", 1}});
    CHECK(local->merge_snapshot("backup.tsv", "none") == 0);
    CHECK(local->words().fixed_position(context, "ci", "丙") == 2);
    CHECK(local->words().count(context, "ci", "乙") == 1);
}

void a_damaged_or_missing_backup_changes_nothing() {
    auto files = memory();
    auto backup = UserData::open("b", files, {});
    backup->words().commit({word("甲", 1, Origin::Added, 100)});
    CHECK(backup->export_snapshot("backup.tsv"));
    auto local = UserData::open("u", files, {});
    CHECK(local->merge_snapshot("absent.tsv", "none") == -1);
    std::string content = files->content("backup.tsv");
    content.resize(content.size() - 3);
    files->set("backup.tsv", content);
    CHECK(local->merge_snapshot("backup.tsv", "none") == -1);
    CHECK(units(*local, "甲") == 0);
}

void clearing_removes_everything_including_quarantine() {
    auto files = memory();
    auto data = UserData::open("u", files, {});
    data->words().commit({word("甲", 1, Origin::Added, 100)});
    data->phrases().add("nh", "一");
    files->set("u/quarantine/old", "x");
    CHECK(data->clear());
    CHECK(data->words().empty());
    CHECK(data->phrases().phrases().empty());
    for (const auto &file : files->contents()) CHECK(file.first.rfind("u/", 0) != 0);
    data->words().commit({word("乙", 1, Origin::Added, 100)});
    auto reopened = UserData::open("u", files, {});
    CHECK(units(*reopened, "甲") == 0);
    CHECK(units(*reopened, "乙") == 1);
}

} // namespace

int main() {
    the_newer_side_wins_and_formal_words_beat_temporary_ones();
    local_places_and_counts_are_kept();
    a_damaged_or_missing_backup_changes_nothing();
    clearing_removes_everything_including_quarantine();
    return report();
}
