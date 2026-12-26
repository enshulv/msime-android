#include "support.h"

#include <fstream>
#include <iterator>

static std::string bytes(const std::string &path) {
    std::ifstream in(path, std::ios::binary);
    return {std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "source_rules");
        MsimeSession *s = fixture.s;

        msime_set_option_by_key(s, "general.emoji_mixed_input", 1);
        type_letters(s, "nihao");
        CHECK(has_candidate(s, "👋"));
        CHECK(msime_pin_candidate(s, "👋") == 0);
        CHECK(msime_user_word_count(s) == 0);
        CHECK(bytes(fixture.user_data + "/journal.tsv").empty());

        CHECK(msime_submit_candidate(s, msime_composition_version(s), "cloud", "云端结果", "", 0) == 1);
        CHECK(has_candidate(s, "云端结果"));
        CHECK(msime_pin_candidate(s, "云端结果") == 0);
        CHECK(msime_delete_candidate(s, "云端结果") == 0);
        CHECK(msime_user_word_count(s) == 0);
        CHECK(bytes(fixture.user_data + "/journal.tsv").empty());

        CHECK(msime_pin_candidate(s, "你好") == 1);
    }
    return report();
}
