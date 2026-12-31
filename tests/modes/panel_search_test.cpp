#include "mode_support.h"

#include <algorithm>

namespace {

std::vector<std::string> found(MsimeSession *s, char group, const char *code, int limit = 40) {
    std::vector<std::string> out;
    const int count = msime_panel_search(s, group, code, limit);
    for (int i = 0; i < count; ++i) out.push_back(msime_panel_search_item(s, i));
    return out;
}

bool has(const std::vector<std::string> &items, const std::string &wanted) {
    return std::find(items.begin(), items.end(), wanted) != items.end();
}

void every_state(MsimeSession *s) {
    CHECK(found(s, 'E', "xiaolian").front() == "😀");
    CHECK(found(s, 'E', "laugh").front() == "😀");
    CHECK(has(found(s, 'S', "jiantou"), "→"));
    CHECK(!found(s, 'M', "kaixin").empty());
}

std::string named(MsimeSession *s, char group, const char *code, const std::string &text) {
    const auto items = found(s, group, code);
    const auto at = std::find(items.begin(), items.end(), text) - items.begin();
    return msime_panel_search_name(s, static_cast<int>(at));
}

void symbols_are_found_by_the_way_they_look() {
    MsimeSession *s = msime_create();
    for (const auto &[drawn, symbol] : std::vector<std::pair<const char *, const char *>>{
             {"->", "→"}, {"1/2", "½"}, {"!=", "≠"}, {"(1)", "①"}, {"(C)", "©"}, {"km", "㎞"}}) {
        CHECK(found(s, 'S', drawn).front() == symbol);
    }
    CHECK(found(s, 'E', ":)").front() == "😊");
    CHECK(found(s, 'S', "3/").front() == "¾");
    msime_destroy(s);
}

void everything_found_says_what_it_is(MsimeSession *s) {
    CHECK(named(s, 'S', "->", "→") == "右箭头");
    CHECK(named(s, 'S', "zjt", "←") == "左箭头");
    CHECK(named(s, 'E', "fengye", "🍁") == "枫叶");
    CHECK(named(s, 'E', "微笑", "😊") == "微笑");
    CHECK(has(found(s, 'S', "箭头"), "→"));
    CHECK(named(s, 'E', "🍁", "🍁") == "枫叶");
    CHECK(std::string(msime_panel_search_name(s, 999)).empty());
}

void few_matches_bring_their_kin(MsimeSession *s) {
    const auto half = found(s, 'S', "1/2");
    const auto third = std::find(half.begin(), half.end(), "⅓") - half.begin();
    CHECK(third > 0 && static_cast<size_t>(third) < half.size());
    CHECK(msime_panel_search_akin(s, static_cast<int>(third)) == 1);
    CHECK(msime_panel_search_akin(s, 0) == 0);
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "panel_search");
    MsimeSession *s = fixture.s;
    for (const char *key : {"utility.emoji_mode", "utility.kaomoji_mode", "utility.symbol_mode"}) {
        msime_set_option_by_key(s, key, 0);
    }
    for (int scheme = 0; scheme <= 4; ++scheme) {
        msime_set_scheme(s, scheme);
        every_state(s);
    }
    msime_set_scheme(s, 0);
    msime_set_mode(s, 1);
    every_state(s);
    msime_set_mode(s, 0);

    msime_set_scheme(s, 1);
    CHECK(found(s, 'E', "xnlm").front() == "😀");
    CHECK(found(s, 'S', "hianeee").empty());
    msime_set_scheme(s, 0);
    CHECK(!has(found(s, 'E', "xnlm"), "😀"));

    enter_keys(s, "nihao");
    const std::vector<std::string> before = texts(s);
    CHECK(!found(s, 'E', "xiao").empty());
    CHECK(texts(s) == before);
    CHECK(std::string(msime_raw(s)) == "nihao");

    CHECK(found(s, 'E', "xiao", 5).size() == 5);
    CHECK(found(s, 'E', "").empty());
    symbols_are_found_by_the_way_they_look();
    everything_found_says_what_it_is(s);
    few_matches_bring_their_kin(s);
    CHECK(found(s, 'E', "qqqqq").empty());
    CHECK(found(s, 'K', "xiao").empty());
    CHECK(msime_panel_search(nullptr, 'E', "xiao", 5) == 0);
    CHECK(std::string(msime_panel_search_item(s, 99)).empty());
    return report();
}
