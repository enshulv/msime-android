#include "grid_fixture.h"

#include "msime/capi/nine_key.h"

#include <fstream>

using grid_fixture::list;
using grid_fixture::typed;

namespace {

const std::string kStrokes = "grid_stroke_data.txt";

void write_strokes() {
    std::ofstream out(kStrokes, std::ios::binary);
    out << "# hand written test data\r\n你\tpspzspn\n米\tnphspn\n好\tzphzsh\n";
}

void without_data_nothing_is_filtered(MsimeSession *s) {
    CHECK(msime_grid_strokes_available(s) == 0);
    CHECK_TEXT(typed(s, "64426"), "你好 | 米好 | 你 | 米 | ogham");
    CHECK(msime_grid_filter_strokes(s, "ps") == 0);
    CHECK_TEXT(list(s), "你好 | 米好 | 你 | 米 | ogham");
    CHECK(msime_grid_load_strokes(s, "grid_stroke_missing.txt") == 0);
    CHECK(msime_grid_strokes_available(s) == 0);
}

void the_first_character_starts_with_the_strokes(MsimeSession *s) {
    CHECK(msime_grid_load_strokes(s, kStrokes.c_str()) == 1);
    CHECK(msime_grid_strokes_available(s) == 1);
    typed(s, "64426");
    CHECK(msime_grid_filter_strokes(s, "ps") == 1);
    CHECK_TEXT(list(s), "你好 | 你");
    CHECK(msime_grid_filter_strokes(s, "n") == 1);
    CHECK_TEXT(list(s), "米好 | 米");
    CHECK(msime_grid_filter_strokes(s, "") == 1);
    CHECK_TEXT(list(s), "你好 | 米好 | 你 | 米 | ogham");
}

void only_the_five_strokes_are_accepted(MsimeSession *s) {
    typed(s, "64426");
    CHECK(msime_grid_filter_strokes(s, "pq") == 0);
    CHECK_TEXT(list(s), "你好 | 米好 | 你 | 米 | ogham");
    msime_clear(s);
    CHECK(msime_grid_filter_strokes(s, "p") == 0);
}

void the_filter_lasts_until_the_composition_ends(MsimeSession *s) {
    typed(s, "64426");
    CHECK(msime_grid_filter_strokes(s, "ps") == 1);
    CHECK_TEXT(std::string(msime_select(s, 1)), "你");
    CHECK(msime_composing(s) == 1);
    CHECK(msime_candidate_count(s) == 1);
    CHECK(std::string(msime_candidate_source(s, 0)) == "raw");
    CHECK_TEXT(typed(s, "64426"), "你好 | 米好 | 你 | 米 | ogham");
}

void grid_helpcode_replaces_the_strokes(MsimeSession *s) {
    CHECK(msime_set_option_by_key(s, "android.grid_helpcode", 1) == 1);
    CHECK(msime_set_option_by_key(s, "helpcode.quanpin_helpcode", 1) == 1);
    msime_set_grid(s, 1);
    msime_clear(s);
    grid_fixture::type(s, "bu");
    const std::string plain = list(s);
    CHECK(msime_grid_filter_strokes(s, "n") == 1);
    grid_fixture::type(s, "|");
    CHECK_TEXT(list(s), plain);
    msime_set_grid(s, 0);
}

} // namespace

int main() {
    write_strokes();
    grid_fixture::Session session("grid_stroke", grid_fixture::words_a());
    MsimeSession *s = session.s;
    without_data_nothing_is_filtered(s);
    the_first_character_starts_with_the_strokes(s);
    only_the_five_strokes_are_accepted(s);
    the_filter_lasts_until_the_composition_ends(s);
    grid_helpcode_replaces_the_strokes(s);
    std::remove(kStrokes.c_str());
    return report();
}
