#include "grid_fixture.h"

#include <filesystem>
#include <fstream>

using grid_fixture::list;
using grid_fixture::typed;

namespace {

const std::string kDirectory = "grid_sensitive_tables/";

grid_fixture::Words words() {
    return {{{"ni", "禁甲", 900},
             {"ni", "你", 800},
             {"ni", "拟", 700},
             {"ni", "逆", 600},
             {"ni", "尼", 500},
             {"ni", "泥", 400},
             {"ni", "倪", 300},
             {"ni", "妮", 200},
             {"mu", "禁乙", 900},
             {"mu", "禁丙", 800},
             {"he", "和", 100}},
            {{"hello", "hello", 900}, {"helm", "banned", 1000}}};
}

int position(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

void write_list() {
    std::filesystem::create_directories(kDirectory);
    std::ofstream out(kDirectory + "sensitive_words.txt", std::ios::binary);
    out << "# test category\r\n禁甲\n\n禁乙\n禁丙\nBanned\n中华人民禁\n";
}

void listed_words_leave_the_first_page(MsimeSession *s) {
    CHECK_TEXT(typed(s, "64"), "你 | 拟 | 逆 | 尼 | 泥 | 倪 | 禁甲 | 妮");
}

void words_alone_are_shown_in_their_order(MsimeSession *s) {
    CHECK_TEXT(typed(s, "68"), "禁乙 | 禁丙");
}

void a_listed_english_word_takes_no_seat(MsimeSession *s) {
    CHECK(msime_set_option_by_key(s, "general.cn_en_mixed_input_min_chars", 2) == 1);
    typed(s, "43");
    CHECK_TEXT(list(s, 3), "和 | hello | banned");
}

void a_listed_completion_stays_off_the_second_place() {
    grid_fixture::Session session(kDirectory + "completion", {{{"zhong", "中", 100},
                                                               {"zhong", "种", 90},
                                                               {"zhong'hua'ren'min", "中华人民", 1000},
                                                               {"zhong'hua'ren'min'gong'he'guo", "中华人民禁", 5000}},
                                                              {}});
    CHECK_TEXT(typed(session.s, "94664482736646"), "中华人民 | 中 | 种 | 中华人民禁");
}

void a_word_the_user_chose_keeps_its_place(MsimeSession *s) {
    typed(s, "64");
    CHECK(position(s, "禁甲") == 6);
    CHECK_TEXT(std::string(msime_select(s, 6)), "禁甲");
    typed(s, "64");
    CHECK(position(s, "禁甲") == 0);
}

} // namespace

int main() {
    write_list();
    grid_fixture::Session session(kDirectory + "session", words());
    MsimeSession *s = session.s;
    listed_words_leave_the_first_page(s);
    words_alone_are_shown_in_their_order(s);
    a_listed_english_word_takes_no_seat(s);
    a_word_the_user_chose_keeps_its_place(s);
    a_listed_completion_stays_off_the_second_place();
    return report();
}
