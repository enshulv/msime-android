#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "frequency");
        MsimeSession *s = fixture.s;
        // user dictionary learning: selecting a non-top candidate promotes it next time
        msime_clear(s);
        type_letters(s, "shijie");
        {
            std::string top = msime_candidate_text(s, 0);
            std::string second = msime_candidate_text(s, 1);
            std::string committed = msime_select(s, 1);
            CHECK(committed == second);
            CHECK(msime_user_word_count(s) >= 1);
            msime_clear(s);
            type_letters(s, "shijie");
            std::printf("learned: %s -> top now: %s (was %s)\n", committed.c_str(), msime_candidate_text(s, 0),
                        top.c_str());
            CHECK(msime_candidate_text(s, 0) == committed);
        }
        msime_save_user_dictionary(s);
    }
    return report();
}
