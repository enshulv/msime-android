#include "grid_fixture.h"

#include "msime/capi/helpcode.h"

using grid_fixture::type;

namespace {

constexpr int kQuanpin = 0;
constexpr int kShuangpin = 1;

std::string lines_of(MsimeSession *session) {
    std::string out = msime_preedit(session);
    out += std::string(" | ") + msime_preedit_split(session);
    out += std::string(" | ") + msime_preedit_full(session);
    return out;
}

std::string typed(int scheme, const char *keys) {
    grid_fixture::Session owned("typed_case", grid_fixture::words_a());
    msime_set_scheme(owned.s, scheme);
    for (const char *key = keys; *key; ++key) msime_input_letter_as_typed(owned.s, *key);
    return lines_of(owned.s);
}

void capitals_look_as_they_were_typed() {
    CHECK_TEXT(typed(kShuangpin, "NIHC"), "NIHC | NIHC | NIHC");
    CHECK_TEXT(typed(kShuangpin, "Nihc"), "Nihc | Nihc | Nihc");
    CHECK_TEXT(typed(kShuangpin, "NihC"), "NihC | NihC | NihC");
    CHECK_TEXT(typed(kQuanpin, "NIHAO"), "NIHAO | NIHAO | NIHAO");
    CHECK_TEXT(typed(kQuanpin, "niHAO"), "niHAO | niHAO | niHAO");
}

void small_letters_are_still_cut_into_syllables() {
    CHECK_TEXT(typed(kQuanpin, "nihao"), "ni hao | ni hao | ni hao");
    CHECK_TEXT(typed(kShuangpin, "nihc"), "nihc | ni'hc | ni'hao");
}

void capitals_stay_after_a_word_is_chosen() {
    grid_fixture::Session owned("typed_case_chosen", grid_fixture::words_a());
    msime_set_scheme(owned.s, kQuanpin);
    for (const char key : std::string("niHAO")) msime_input_letter_as_typed(owned.s, key);
    for (int i = 0; i < msime_candidate_count(owned.s); ++i) {
        if (std::string(msime_candidate_text(owned.s, i)) != "你") continue;
        msime_select(owned.s, i);
        break;
    }
    CHECK_TEXT(msime_preedit(owned.s), "HAO");
}

} // namespace

int main() {
    capitals_look_as_they_were_typed();
    small_letters_are_still_cut_into_syllables();
    capitals_stay_after_a_word_is_chosen();
    return report();
}
