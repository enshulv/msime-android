#include "grid_fixture.h"

#include "msime/capi/nine_key.h"

#include <filesystem>
#include <fstream>

using grid_fixture::typed;

namespace {

const std::string kDirectory = "grid_symbol_tables/";

int position(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

void option(MsimeSession *s, const char *key, int value) {
    CHECK(msime_set_option_by_key(s, key, value) == 1);
}

} // namespace

int main() {
    std::filesystem::create_directories(kDirectory);
    std::ofstream(kDirectory + "symbol_codes.tsv", std::ios::binary) << "ni\t◆\t1\nmi\t◇\t0\nnih\t■\t1\n";
    {
        grid_fixture::Session session(kDirectory + "session",
                                      {{{"ni", "你", 100}, {"mi", "米", 50}, {"ni'hao", "你好", 1000}}, {}});
        MsimeSession *s = session.s;

        typed(s, "64");
        const int at = position(s, "◆");
        CHECK(at > 0);
        CHECK_TEXT(std::string(msime_candidate_source(s, at)), "symbol");
        CHECK(msime_candidate_consumed(s, at) == 2);
        CHECK(position(s, "◇") == -1);
        CHECK(position(s, "■") == -1);

        typed(s, "6");
        CHECK(position(s, "◆") == -1);

        typed(s, "64");
        CHECK(msime_grid_single_characters(s, 1) == 1);
        CHECK(position(s, "◆") == -1);

        option(s, "general.symbol_mixed_input", 0);
        typed(s, "64");
        CHECK(position(s, "◆") == -1);
        option(s, "general.symbol_mixed_input", 1);
        option(s, "utility.mixed_candidates", 0);
        typed(s, "64");
        CHECK(position(s, "◆") == -1);
    }
    return report();
}
