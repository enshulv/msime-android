#include "language_support.h"
#include "msime/capi/language_model.h"
#include "support.h"

#include <sstream>
#include <string>

namespace {

struct Touched {
    const char *letters;
    const char *near;
    const char *text;
};

constexpr Touched kStruckAtTheEdge[] = {
    {"haodwya", "j2,g2,b0;s13,w0,z0;p25,l0,i0;f3,r2,s1;e84,q0,r0;t4,u1,r0;s11,w0,q0", "好的呀"},
    {"queshishj", "w3,a0,e0;y4,i1,h0;r10,d1,w0;a11,z0,d0;g73,j0,b0;u47,j1,o0;a3,z2,d2;g9,b1,j0;i93,k48,u4", "确实是"},
    {"wkfile", "e29,s1,q0;o52,l27,i4;g6,c3,d1;u98,j0,o0;k3,o0,p0;r8,w1,d0", "我服了"},
};

std::string type_with_landings(MsimeSession *s, const std::string &letters, const std::string &near) {
    std::istringstream keys(near);
    msime_clear(s);
    for (const char letter : letters) {
        std::string neighbours;
        std::getline(keys, neighbours, ';');
        std::istringstream each(neighbours);
        std::string one;
        while (std::getline(each, one, ',')) msime_land_next_letter(s, one[0], std::stoi(one.substr(1)));
        msime_input_letter(s, letter);
    }
    return msime_candidate_count(s) > 0 ? msime_candidate_text(s, 0) : "";
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "boundary_touch");
    stop_sentence_clock(fixture.s);
    MsimeSession *s = fixture.s;
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 1) == 1);
    MsimeLanguageModel *model = msime_language_model_open((fixture.dict_dir + "/../model/sc.lm").c_str());
    CHECK(model);
    msime_set_language_model(s, model);

    for (const Touched &one : kStruckAtTheEdge) {
        CHECK(type_with_landings(s, one.letters, one.near) == one.text);
        CHECK(std::string(msime_raw(s)) == one.letters);
    }
    for (const Touched &one : kStruckAtTheEdge) {
        msime_clear(s);
        type_letters(s, one.letters);
        CHECK(std::string(msime_candidate_text(s, 0)) != one.text);
    }
    return report();
}
