#include "support.h"

#include <ctime>
#include <set>

static std::string today() {
    const std::time_t now = std::time(nullptr);
    char text[16] = {};
    std::strftime(text, sizeof(text), "%Y-%m-%d", std::localtime(&now));
    return text;
}

static std::string results(MsimeSession *s, int count) {
    std::string out;
    for (int i = 0; i < count && i < msime_local_result_count(s); ++i)
        out += std::string(msime_local_result_text(s, i)) + " ";
    return out;
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "panel_tables");
        MsimeSession *s = fixture.s;

        const std::string before = today();
        type_letters(s, "rq");
        const bool shown = has_candidate(s, before) || has_candidate(s, today());
        CHECK(shown);
        msime_clear(s);

        msime_add_quick_phrase(s, "dz", "地址一号");
        const int last = msime_quick_phrase_count(s) - 1;
        CHECK(std::string(msime_quick_phrase_code(s, last)) == "dz");
        CHECK(std::string(msime_quick_phrase_text(s, last)) == "地址一号");

        CHECK(std::string(msime_emoji_category_name(0)) == "表情");
        CHECK(msime_query_emoji_category(s, 0, 3) == 3);
        CHECK(results(s, 3) == "😀 😃 😄 ");

        CHECK(msime_query_kaomoji(s, "", 5000) == 1400);
        CHECK(std::string(msime_local_result_text(s, 0)) == "!(*￣(￣　*)");
        CHECK(std::string(msime_local_result_text(s, 1)) == "$_$");
        CHECK(msime_query_kaomoji(s, "", 2) == 2);
        std::set<std::string> distinct;
        const int all = msime_query_kaomoji(s, "", 5000);
        for (int i = 0; i < all; ++i) distinct.insert(msime_local_result_text(s, i));
        CHECK(static_cast<int>(distinct.size()) == all);

        CHECK(std::string(msime_symbol_group_name(0)) == "标点");
        CHECK(msime_symbol_group_size(0) > 3);
        CHECK(std::string(msime_symbol_group_item(0, 0)) == "。");
        CHECK(std::string(msime_symbol_group_item(0, 1)) == "．");
        CHECK(std::string(msime_symbol_group_item(0, 2)) == "，");
    }
    return report();
}
