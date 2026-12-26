#include "mode_support.h"
#include "msime/capi/modes.h"

#include <cstring>

namespace {

int refuses(void *user, const char *text) {
    return std::strcmp(text, static_cast<const char *>(user)) != 0;
}

int refuses_everything(void *, const char *) {
    return 0;
}

void expect_completion_hidden(MsimeSession *s, const std::string &keys, size_t at) {
    msime_set_glyph_probe(s, nullptr, nullptr);
    enter_keys(s, keys);
    std::vector<std::string> expected = texts(s);
    CHECK(expected.size() > at + 1);
    if (expected.size() <= at + 1) return;
    static std::string hidden;
    hidden = expected[at];
    expected.erase(expected.begin() + static_cast<std::ptrdiff_t>(at));
    msime_set_glyph_probe(s, refuses, hidden.data());
    enter_keys(s, keys);
    std::vector<std::string> shown = texts(s);
    CHECK(shown.size() >= expected.size());
    if (shown.size() > expected.size()) shown.resize(expected.size());
    CHECK(shown == expected);
}

void expect_hidden(MsimeSession *s, const std::string &keys) {
    msime_set_glyph_probe(s, nullptr, nullptr);
    enter_keys(s, keys);
    const std::vector<std::string> all = texts(s);
    CHECK(all.size() > 1);
    if (all.size() < 2) return;
    static std::string hidden;
    hidden = all.front();
    msime_set_glyph_probe(s, refuses, hidden.data());
    enter_keys(s, keys);
    CHECK(!has_candidate(s, hidden.c_str()));
    CHECK(std::string(msime_candidate_text(s, 0)) == all[1]);
    CHECK(static_cast<size_t>(msime_candidate_count(s)) >= all.size() - 1);
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "glyph_filter");
    MsimeSession *s = fixture.s;
    msime_set_option_by_key(s, "utility.emoji_mode", 1);
    msime_set_option_by_key(s, "utility.kaomoji_mode", 1);

    expect_hidden(s, "Exl");
    expect_hidden(s, "Mh");
    expect_hidden(s, "Sxl");

    msime_set_glyph_probe(s, refuses_everything, nullptr);
    CHECK_LIST(s, "Yhel", "hel");
    expect_completion_hidden(s, "Yhel", 1);
    expect_completion_hidden(s, "Yhel", 3);

    return report();
}
