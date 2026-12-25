#include "mode_support.h"

#include "msime/modes/v_mode.h"

#include <random>

namespace {

constexpr int kRounds = 4000;

std::string random_bytes(std::mt19937 &random, const std::string &alphabet, size_t longest) {
    std::string out(std::uniform_int_distribution<size_t>(0, longest)(random), ' ');
    for (char &ch : out) {
        ch = alphabet.empty() ? static_cast<char>(std::uniform_int_distribution<int>(1, 255)(random))
                              : alphabet[std::uniform_int_distribution<size_t>(0, alphabet.size() - 1)(random)];
    }
    return out;
}

void touch(MsimeSession *s) {
    msime_preedit(s);
    const int count = msime_candidate_count(s);
    for (int i = 0; i < count; ++i) CHECK(msime_candidate_text(s, i)[0] != '\0');
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "mode_fuzz");
    MsimeSession *s = fixture.s;
    std::mt19937 random(20261225);
    const std::string arithmetic = "0123456789.+-*/%^() ";

    for (int round = 0; round < kRounds * 5; ++round) {
        msime::query_v_mode(random_bytes(random, round % 2 ? arithmetic : "", 80));
    }
    msime::query_v_mode(std::string(100000, '('));
    msime::query_v_mode(std::string(100000, '9'));

    const std::string guides = "VvTUEMSJY";
    const std::string keys = arithmetic + "abcdefghijklmnopqrstuvwxyzAVTUEMSJY';:$,";
    for (const char *key : {"utility.emoji_mode", "utility.kaomoji_mode"}) msime_set_option_by_key(s, key, 1);
    const auto draw = [&random](int choices) { return std::uniform_int_distribution<int>(0, choices - 1)(random); };
    for (int round = 0; round < kRounds; ++round) {
        msime_set_scheme(s, draw(5));
        msime_set_shuangpin(s, draw(9));
        msime_clear(s);
        const char guide = guides[static_cast<size_t>(draw(static_cast<int>(guides.size())))];
        const int way = draw(3);
        if (way == 0) {
            msime_set_raw(s, (guide + random_bytes(random, "", 90)).c_str());
        } else if (way == 1) {
            msime_set_raw(s, (guide + random_bytes(random, keys, 90)).c_str());
        } else {
            msime_input_letter(s, guide);
            type_keys(s, random_bytes(random, keys, 24));
        }
        touch(s);
        if (draw(2)) msime_backspace(s);
        msime_enter(s);
        msime_space(s);
    }
    msime_set_scheme(s, 0);
    msime_clear(s);
    msime_input_letter(s, 'V');
    for (int i = 0; i < 500; ++i) msime_input_letter(s, '(');
    CHECK(std::string(msime_raw(s)).size() <= 65);
    return report();
}
