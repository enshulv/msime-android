#include "msime/capi/english.h"
#include "support.h"

#include <fstream>
#include <iterator>

namespace {

std::string journal(const Fixture &fixture) {
    std::ifstream in(fixture.user_data + "/journal.tsv", std::ios::binary);
    return {std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
}

void set(MsimeSession *s, const char *key, int value) {
    CHECK(msime_set_option_by_key(s, key, value) == 1);
}

int index_of(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

void retype(MsimeSession *s, const std::string &letters) {
    msime_clear(s);
    type_letters(s, letters);
}

void pick(MsimeSession *s, const std::string &text) {
    const int at = index_of(s, text);
    CHECK(at >= 0);
    if (at >= 0) msime_select(s, at);
}

void choose_a_later_word(MsimeSession *s) {
    retype(s, "gongshi");
    CHECK(msime_candidate_count(s) > 2);
    msime_select(s, 2);
}

void compose_from_pieces(MsimeSession *s) {
    retype(s, "nihaoshijie");
    pick(s, "你好");
    pick(s, "世界");
}

void enter_an_english_word(MsimeSession *s) {
    msime_set_mode(s, 1);
    retype(s, "Msime");
    CHECK(std::string(msime_enter(s)) == "Msime");
    msime_set_mode(s, 0);
}

void choose_a_writing(MsimeSession *s) {
    set(s, "input.character_set", 1);
    msime_set_region(s, "TW");
    retype(s, "limian");
    pick(s, "裏面");
    set(s, "input.character_set", 0);
}

using Action = void (*)(MsimeSession *);

void run(int argc, char **argv, const std::string &name, Action action, int learning) {
    Fixture fixture(argc, argv, name + std::to_string(learning));
    MsimeSession *s = fixture.s;
    set(s, "android.learning", learning);
    const std::string before = journal(fixture);
    action(s);
    const bool wrote = journal(fixture) != before;
    if (wrote != (learning == 1)) std::printf("%s with learning %d\n", name.c_str(), learning);
    CHECK(wrote == (learning == 1));
}

} // namespace

int main(int argc, char **argv) {
    for (const int learning : {0, 1}) {
        run(argc, argv, "later_word", choose_a_later_word, learning);
        run(argc, argv, "pieces", compose_from_pieces, learning);
        run(argc, argv, "english_word", enter_an_english_word, learning);
        run(argc, argv, "writing", choose_a_writing, learning);
    }
    {
        Fixture fixture(argc, argv, "asked_for_while_learning_is_off");
        MsimeSession *s = fixture.s;
        set(s, "android.learning", 0);
        retype(s, "gongshi");
        const std::string before = journal(fixture);
        CHECK(msime_pin_candidate(s, msime_candidate_text(s, 2)) == 1);
        CHECK(journal(fixture) != before);
    }
    return report();
}
