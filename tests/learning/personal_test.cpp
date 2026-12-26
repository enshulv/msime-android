#include "store_support.h"

#include "learning/personal_counts.h"
#include "msime/learning/user_data.h"

#include <fstream>
#include <iterator>

namespace {

using msime::DictionaryKind;
using msime::learning::count_personal;

msime::UserDictionary &fresh(std::shared_ptr<msime::learning::UserData> &data,
                             const std::shared_ptr<store_test::MemoryFiles> &files) {
    data = msime::learning::UserData::open("u", files, {});
    return data->words();
}

void counts_add_up_over_readings_and_survive_a_reload() {
    auto files = store_test::memory();
    {
        std::shared_ptr<msime::learning::UserData> data;
        auto &user = fresh(data, files);
        CHECK(!user.has_personal_counts());
        count_personal(*msime::LearningPermit::when(true), user, {{"nian'huo", "年货"}, {"nian'huo", "年货"}}, 2);
        count_personal(*msime::LearningPermit::when(true), user, {{"nian'he", "年货"}}, 1);
        CHECK(user.has_personal_counts());
        CHECK(user.personal_count("年货") == 3);
    }
    std::shared_ptr<msime::learning::UserData> data;
    CHECK(fresh(data, files).personal_count("年货") == 3);
}

void single_characters_and_other_scripts_are_not_counted() {
    msime::UserDictionary user;
    count_personal(*msime::LearningPermit::when(true), user, {{"mi", "米"}, {"ka'la'ok", "卡拉OK"}, {"ab", "ab"}}, 2);
    CHECK(!user.has_personal_counts());
}

void deleting_or_removing_the_word_clears_its_count() {
    msime::UserDictionary user;
    count_personal(*msime::LearningPermit::when(true), user, {{"nian'huo", "年货"}, {"ni'hao", "你好"}}, 2);
    user.commit({msime::learning::DeleteRecord{{DictionaryKind::Pinyin, "nian'huo", "年货"}, 1}});
    CHECK(user.personal_count("年货") == 0);
    user.commit({msime::learning::RemoveRecord{{DictionaryKind::Pinyin, "ni'hao", "你好"}}});
    CHECK(!user.has_personal_counts());
}

void an_oversized_table_is_halved_until_it_fits() {
    msime::UserDictionary user;
    const char *words[] = {"甲甲", "乙乙", "丙丙", "丁丁", "戊戊"};
    const int counts[] = {2, 2, 4, 6, 8};
    for (int i = 0; i < 4; ++i)
        count_personal(*msime::LearningPermit::when(true), user, {{"a", words[i]}}, counts[i], 4);
    CHECK(user.personal_size() == 4);
    count_personal(*msime::LearningPermit::when(true), user, {{"a", words[4]}}, counts[4], 4);
    CHECK(user.personal_size() == 3);
    CHECK(user.personal_count(words[0]) == 0);
    CHECK(user.personal_count(words[2]) == 1);
    CHECK(user.personal_count(words[3]) == 1);
    CHECK(user.personal_count(words[4]) == 2);
}

int lines_of(const std::string &content) {
    int lines = 0;
    for (const char ch : content) lines += ch == '\n';
    return lines;
}

void picking_a_word_counts_it_in_the_same_journal_line(int argc, char **argv) {
    Fixture fixture(argc, argv, "personal");
    const std::string journal = fixture.user_data + "/journal.tsv";
    type_letters(fixture.s, "shijie");
    const std::string chosen = msime_select(fixture.s, 1);
    std::ifstream in(journal, std::ios::binary);
    const std::string content{std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
    CHECK(content.find("personal\tshi'jie\t" + chosen + "\t2") != std::string::npos);
    CHECK(lines_of(content) == 2);

    msime_set_option(fixture.s, 10, 0);
    type_letters(fixture.s, "nihao");
    const std::string unlearned = msime_select(fixture.s, 0);
    std::ifstream again(journal, std::ios::binary);
    const std::string after{std::istreambuf_iterator<char>(again), std::istreambuf_iterator<char>()};
    CHECK(after == content);
}

} // namespace

int main(int argc, char **argv) {
    counts_add_up_over_readings_and_survive_a_reload();
    single_characters_and_other_scripts_are_not_counted();
    deleting_or_removing_the_word_clears_its_count();
    an_oversized_table_is_halved_until_it_fits();
    picking_a_word_counts_it_in_the_same_journal_line(argc, argv);
    return report();
}
