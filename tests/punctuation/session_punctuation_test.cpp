#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "session_punctuation");
        MsimeSession *s = fixture.s;
        // punctuation
        CHECK(std::string(msime_punctuation(s, ',')) == "，");
        msime_set_option_by_key(s, "input.punctuation_lock", 2);
        CHECK(std::string(msime_punctuation(s, ',')) == ",");
        msime_set_option_by_key(s, "input.punctuation_lock", 0);
        msime_set_mode(s, 1);
        CHECK(std::string(msime_punctuation(s, ',')) == ",");
        msime_set_option_by_key(s, "input.punctuation_lock", 1);
        CHECK(std::string(msime_punctuation(s, ',')) == "，");
        msime_set_option_by_key(s, "android.full_width", 1);
        msime_set_option_by_key(s, "input.punctuation_lock", 0);
        CHECK(std::string(msime_punctuation(s, '.')) == ".");
        msime_set_option_by_key(s, "input.punctuation_lock", 2);
        CHECK(std::string(msime_punctuation(s, '.')) == ".");
        msime_set_mode(s, 0);
        CHECK(std::string(msime_punctuation(s, '.')) == "．");
        std::printf("punctuation done\n");
    }
    return report();
}
