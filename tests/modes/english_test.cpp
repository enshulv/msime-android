#include "support.h"

namespace {

int index_of(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

std::string candidates_for(MsimeSession *s, const std::string &letters, int limit) {
    msime_clear(s);
    type_letters(s, letters);
    const std::string out = join_candidates(s, limit);
    std::printf("english %s -> %s\n", letters.c_str(), out.c_str());
    return out;
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "english");
    MsimeSession *s = fixture.s;
    msime_set_mode(s, 1);

    CHECK(candidates_for(s, "hel", 5) == "help | held | helpful | hello | helps");
    CHECK(candidates_for(s, "he", 5) == "he | here | help | health | her");
    CHECK(candidates_for(s, "wiki", 5) == "wiki | Wikipedia | wikipedia | Wikimedia | wikis");
    CHECK(candidates_for(s, "syste", 3) == "system | systems | systematic");
    candidates_for(s, "s", 20);
    CHECK(index_of(s, "such") >= 0 && index_of(s, "such") < 20);
    candidates_for(s, "c", 20);
    CHECK(index_of(s, "could") >= 0 && index_of(s, "could") < 20);
    CHECK(msime_candidate_count(s) == 1000);

    candidates_for(s, "NA", 3);
    CHECK(std::string(msime_candidate_text(s, 0)) == "NAME");
    CHECK(index_of(s, "NASA") >= 0);
    CHECK(std::string(msime_preedit(s)) == "NA");

    CHECK(candidates_for(s, "kerrage", 4) == "kerrage | courage | carriage | Kresge");
    CHECK(candidates_for(s, "Kerrage", 2) == "Kerrage | Courage");
    CHECK(candidates_for(s, "conectivity", 3) == "conectivity | connectivity | conductivity");
    CHECK(candidates_for(s, "recieve", 2) == "recieve | receive");
    CHECK(candidates_for(s, "goverment", 2) == "goverment | government");
    candidates_for(s, "helo", 8);
    CHECK(index_of(s, "Heloise") == 0);
    CHECK(index_of(s, "hello") < 0);
    CHECK(candidates_for(s, "qzxv", 8) == "qzxv");
    CHECK(candidates_for(s, "qzx", 8) == "qzx");

    CHECK(candidates_for(s, "hel", 1) == "help");
    CHECK(std::string(msime_space(s)) == "hel ");

    return report();
}
