#include "grid_fixture.h"

#include "msime/capi/nine_key.h"

#include <filesystem>
#include <fstream>

using grid_fixture::typed;

namespace {

const std::string kDirectory = "grid_frequency_tables/";

std::string left_column(MsimeSession *s, int limit) {
    std::string out;
    for (int i = 0; i < msime_grid_choice_count(s) && i < limit; ++i) {
        if (!out.empty()) out += " ";
        out += msime_grid_choice_text(s, i);
    }
    return out;
}

void the_reading_line_keeps_the_spelling_the_dictionary_favours() {
    std::ofstream(kDirectory + "syllable_frequency.tsv", std::ios::binary)
        << "a\t5000\ne\t5000\no\t5000\njiu\t1000\nle\t10\nshi\t500\nyou\t1000\nzai\t10\n";
    grid_fixture::Session session(kDirectory + "line", {{{"a", "啊", 5000},
                                                         {"e", "饿", 5000},
                                                         {"o", "哦", 5000},
                                                         {"he", "和", 5000},
                                                         {"jiu", "就", 10},
                                                         {"kou", "口", 100},
                                                         {"le", "了", 1000},
                                                         {"shi", "是", 500},
                                                         {"you", "有", 10},
                                                         {"zai", "在", 1000}},
                                                        {}});
    MsimeSession *s = session.s;
    const std::pair<const char *, const char *> cases[] = {
        {"43556", "he'l'ko"}, {"255", "a'l'l"}, {"257", "a'l's"}, {"259", "a'l'z"}, {"275", "a's'l"}, {"279", "a's'z"},
        {"295", "a'z'l"},     {"297", "a'z's"}, {"299", "a'z'z"}, {"355", "e'l'l"}, {"357", "e'l's"}, {"359", "e'l'z"},
        {"395", "e'z'l"},     {"397", "e'z's"}, {"399", "e'z'z"}, {"655", "o'l'l"}, {"657", "o'l's"}, {"659", "o'l'z"},
        {"675", "o's'l"},     {"679", "o's'z"}, {"695", "o'z'l"}, {"697", "o'z's"}, {"699", "o'z'z"}};
    for (const auto &[keys, line] : cases) {
        msime_clear(s);
        grid_fixture::type(s, keys);
        CHECK_TEXT(std::string(keys) + " " + msime_preedit(s), std::string(keys) + " " + line);
    }
}

} // namespace

int main() {
    std::filesystem::create_directories(kDirectory);
    std::ofstream(kDirectory + "syllable_frequency.tsv", std::ios::binary)
        << "# source: hand written test data\r\nqi\t400\nsi\t300\nri\t200\npi\t100\n";
    {
        grid_fixture::Session session(kDirectory + "session",
                                      {{{"pi", "皮", 30}, {"qi", "七", 100}, {"ri", "日", 20}, {"si", "四", 10}}, {}});
        MsimeSession *s = session.s;

        typed(s, "74");
        CHECK_TEXT(left_column(s, 4), "qi si ri pi");
    }
    the_reading_line_keeps_the_spelling_the_dictionary_favours();
    return report();
}
