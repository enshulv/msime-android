#include "support.h"

#include <string>

static int containing(MsimeSession *s, const std::string &part) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_text(s, i)).find(part) != std::string::npos) return i;
    }
    return -1;
}

static void enter(MsimeSession *s, const std::string &keys) {
    msime_clear(s);
    type_letters(s, keys);
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "latin_sentence");
        MsimeSession *s = fixture.s;

        enter(s, "maiyijiantxu");
        CHECK(containing(s, "T恤") == 0);
        CHECK(std::string(msime_candidate_text(s, 0)) == "买一件T恤");
        CHECK(std::string(msime_candidate_source(s, 0)) == "latin");
        CHECK(msime_space(s) == std::string("买一件T恤"));
        CHECK(msime_composing(s) == 0);
        CHECK(msime_user_word_count(s) == 0);

        enter(s, "maizhee");
        CHECK(containing(s, "买浙E") < 0);

        enter(s, "txu");
        CHECK(containing(s, "T恤") >= 0);
        CHECK(msime_candidate_text(s, containing(s, "T恤")) == std::string("T恤"));

        msime_set_option_by_key(s, "association.sentence_wordlattice", 0);
        enter(s, "maiyijiantxu");
        CHECK(containing(s, "买一件T恤") < 0);
    }
    return report();
}
