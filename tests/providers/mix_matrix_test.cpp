#include "support.h"

#include "msime/capi/nine_key.h"
#include "msime/resources/grid.h"

#include <fstream>
#include <set>
#include <sstream>
#include <vector>

namespace {

const std::set<std::string> kMixed = {"raw",     "phrase", "latin",   "datetime", "datemenu",
                                      "english", "emoji",  "kaomoji", "symbol"};

struct Layout {
    const char *name;
    int grid;
};

constexpr Layout kLayouts[] = {{"26", -1}, {"9", 0}, {"14", 1}, {"18", 2}};

struct Variant {
    const char *name;
    const char *option;
    int value;
    int restore;
};

constexpr Variant kVariants[] = {
    {"on", nullptr, 0, 0},
    {"menu", "utility.date_time_menu", 1, 0},
    {"no-mixed", "utility.mixed_candidates", 0, 1},
    {"no-phrase", "utility.quick_phrase_candidates", 0, 1},
    {"no-date", "utility.date_time_candidates", 0, 1},
    {"no-emoji", "general.emoji_mixed_input", 0, 1},
    {"no-kaomoji", "general.kaomoji_mixed_input", 0, 1},
    {"no-symbol", "general.symbol_mixed_input", 0, 1},
    {"no-english", "general.cn_en_mixed_input", 0, 1},
    {"short-english", "general.cn_en_mixed_input_min_chars", 2, 5},
};

const char *const kKeys[] = {"riqi",    "shijian", "xingqi", "rqsj",         "riqishijian", "sjrq", "rq",
                             "weixiao", "xl",      "alpha",  "yx",           "yxx",         "tixu", "txu",
                             "ppt",     "w",       "u",      "nihaoweixiao", "zqxvw",       "NiDa", "hello",
                             "xila",    "haha",    "kaixin", "jiantou"};

std::string cell(MsimeSession *s, const Layout &layout, const std::string &keys) {
    msime_clear(s);
    if (layout.grid < 0) {
        type_letters(s, keys);
    } else {
        for (char ch : msime::grid_encode(static_cast<msime::KeyGrid>(layout.grid), keys)) {
            if (ch >= '0' && ch <= '9') {
                msime_input_digit(s, ch);
            } else {
                msime_input_letter(s, ch);
            }
        }
    }
    std::string out;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        const std::string source = msime_candidate_source(s, i);
        if (!kMixed.count(source)) continue;
        out += " " + std::to_string(i) + "=" + source + ":" + msime_candidate_text(s, i) + "/" +
               std::to_string(msime_candidate_consumed(s, i));
    }
    return out;
}

std::vector<std::string> observe(int argc, char **argv) {
    std::vector<std::string> lines;
    for (const auto &layout : kLayouts) {
        Fixture fixture(argc, argv, std::string("mix_matrix_") + layout.name);
        MsimeSession *s = fixture.s;
        msime_set_fixed_time(s, 2026, 3, 7, 9, 5, 4, 6);
        msime_set_option_by_key(s, "general.emoji_mixed_input", 1);
        msime_set_option_by_key(s, "general.kaomoji_mixed_input", 1);
        for (const char *text : {"邮箱地址", "有些", "游戏账号", "永远在线"}) msime_add_quick_phrase(s, "yx", text);
        msime_add_quick_phrase(s, "riqi", "纪念日");
        msime_add_quick_phrase(s, "weixiao", "微笑服务");
        if (layout.grid >= 0) {
            msime_set_scheme(s, 2);
            msime_set_grid(s, layout.grid);
        }
        for (const auto &variant : kVariants) {
            if (variant.option) CHECK(msime_set_option_by_key(s, variant.option, variant.value) == 1);
            for (const char *keys : kKeys) {
                lines.push_back(std::string(layout.name) + " " + variant.name + " " + keys + ":" +
                                cell(s, layout, keys));
            }
            if (variant.option) CHECK(msime_set_option_by_key(s, variant.option, variant.restore) == 1);
        }
        if (layout.grid >= 0) {
            for (const char *keys : {"riqi", "weixiao", "yx"}) {
                cell(s, layout, keys);
                msime_grid_single_characters(s, 1);
                std::string out;
                for (int i = 0; i < msime_candidate_count(s); ++i) {
                    const std::string source = msime_candidate_source(s, i);
                    if (kMixed.count(source)) out += " " + std::to_string(i) + "=" + source;
                }
                lines.push_back(std::string(layout.name) + " single " + keys + ":" + out);
                msime_grid_single_characters(s, 0);
            }
        }
    }
    return lines;
}

} // namespace

int main(int argc, char **argv) {
    const std::filesystem::path table =
        std::filesystem::path(MSIME_FIXTURE_DIR).parent_path() / "providers" / "mix_matrix.txt";
    std::vector<std::string> expected;
    std::ifstream file(table, std::ios::binary);
    for (std::string line; std::getline(file, line);) expected.push_back(line);
    const std::vector<std::string> actual = observe(argc, argv);
    CHECK(actual.size() == expected.size());
    for (size_t i = 0; i < actual.size(); ++i) {
        const bool same = i < expected.size() && expected[i] == actual[i];
        if (!same) std::printf("ACTUAL %s\n", actual[i].c_str());
        CHECK(same);
    }
    return report();
}
