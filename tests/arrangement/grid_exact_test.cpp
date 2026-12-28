#include "grid_fixture.h"

#include <filesystem>

using grid_fixture::typed;

namespace {

grid_fixture::Words words() {
    return {{{"da", "打", 500},
             {"da", "大", 400},
             {"da", "达", 30},
             {"da", "答", 20},
             {"fa", "发", 70},
             {"fa", "法", 50},
             {"fa", "罚", 10},
             {"dan", "但", 900000},
             {"dao", "到", 800000},
             {"dang", "当", 700000},
             {"da'an", "答案", 300000},
             {"da'jia", "大家", 5},
             {"fa'xian", "发现", 4},
             {"fa'zi", "法子", 3},
             {"xi", "西", 40},
             {"e", "额", 99},
             {"xian", "先", 900000},
             {"xi'an", "西安", 800000}},
            {}};
}

void the_common_characters_of_the_typed_syllable_lead_and_a_word_keeps_its_place() {
    grid_fixture::Session session("grid_exact", words());
    CHECK_TEXT(typed(session.s, "32"), "打 | 大 | 发 | 法 | 答 | 答案 | 但 | 到 | 当 | 达 | 罚 | 额");
}

void a_whole_word_of_several_syllables_keeps_the_order_by_weight() {
    grid_fixture::Session session("grid_exact_word", words());
    CHECK_TEXT(typed(session.s, "9426"), "先 | 西安 | 西");
}

void one_key_keeps_the_order_by_weight() {
    grid_fixture::Session session("grid_exact_key", {{{"de", "的", 100}, {"e", "额", 99}}, {}});
    CHECK_TEXT(typed(session.s, "3"), "的 | 额");
}

void a_letter_picked_on_a_shared_key_is_not_a_typed_capital() {
    grid_fixture::Session session("grid_exact_capital", words());
    msime_set_grid(session.s, 1);
    CHECK(msime_input_letter(session.s, 'D') == 1);
    CHECK(msime_typed_capitals(session.s) == 0);
    msime_clear(session.s);
    msime_set_scheme(session.s, 0);
    CHECK(msime_input_letter(session.s, 'D') == 1);
    CHECK(msime_typed_capitals(session.s) == 1);
}

struct Shipped {
    int grid;
    const char *keys, *wanted;
};

void common_characters_reach_the_first_page(const std::string &dictionaries) {
    std::filesystem::remove_all("grid_exact_shipped");
    MsimeSession *s = msime_create();
    CHECK(msime_init(s, (dictionaries + "/pinyin.msd").c_str(), (dictionaries + "/english.msd").c_str(),
                     "grid_exact_shipped") == 1);
    msime_set_scheme(s, 2);
    for (const Shipped &probe :
         {Shipped{1, "da", "发"}, Shipped{1, "ma", "妈"}, Shipped{2, "si", "第"}, Shipped{2, "yu", "雨"},
          Shipped{0, "32", "发"}, Shipped{0, "62", "拿"}, Shipped{0, "34", "第"}}) {
        msime_set_grid(s, probe.grid);
        msime_clear(s);
        grid_fixture::type(s, probe.keys);
        const std::string page = join_candidates(s, 6);
        if (page.find(probe.wanted) == std::string::npos) {
            std::printf("FAIL grid %d %s: %s is not among %s\n", probe.grid, probe.keys, probe.wanted, page.c_str());
            ++g_failures;
        }
    }
    msime_destroy(s);
    std::filesystem::remove_all("grid_exact_shipped");
}

} // namespace

int main(int argc, char **argv) {
    the_common_characters_of_the_typed_syllable_lead_and_a_word_keeps_its_place();
    a_whole_word_of_several_syllables_keeps_the_order_by_weight();
    one_key_keeps_the_order_by_weight();
    a_letter_picked_on_a_shared_key_is_not_a_typed_capital();
    common_characters_reach_the_first_page(argc > 1 ? argv[1] : "../../app/src/main/assets/dict");
    return report();
}
