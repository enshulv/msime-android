#include "grid_fixture.h"

#include "msime/resources/local_tables.h"

#include <filesystem>
#include <fstream>

using grid_fixture::typed;

int main() {
    const std::filesystem::path tables = "grid_readings_tables";
    std::filesystem::create_directories(tables);
    std::ofstream(tables / "emoji.tsv") << "nimimimi\t\xF0\x9F\x98\x80\nnimimini\t\xF0\x9F\x98\x82\n";
    msime::load_local_tables(tables.string());
    {
        grid_fixture::Words words;
        const char *const readings[] = {"mi'mi'mi'mi", "mi'mi'mi'ni", "mi'mi'ni'mi", "mi'mi'ni'ni", "mi'ni'mi'mi",
                                        "mi'ni'mi'ni", "mi'ni'ni'mi", "ni'mi'mi'mi", "ni'mi'mi'ni"};
        for (int i = 0; i < 9; ++i) {
            words.pinyin.push_back({readings[i], "词" + std::string(1, static_cast<char>('a' + i)), 900 - i * 100});
        }
        grid_fixture::Session session("grid_readings", words);
        MsimeSession *s = session.s;
        msime_set_option_by_key(s, "association.sentence_wordlattice", 0);
        msime_set_option_by_key(s, "general.emoji_mixed_input", 1);
        typed(s, "64'64'64'64");
        CHECK(has_candidate(s, "\xF0\x9F\x98\x80"));
        CHECK(!has_candidate(s, "\xF0\x9F\x98\x82"));
    }
    std::filesystem::remove_all(tables);
    return report();
}
