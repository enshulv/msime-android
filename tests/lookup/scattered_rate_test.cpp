#include "language_support.h"
#include "msime/capi/language_model.h"
#include "support.h"

#include <algorithm>
#include <fstream>
#include <sstream>
#include <string>

namespace {

constexpr int kMostScattered = 13;
constexpr int kFewestRight = 104;
constexpr int kSentences = 176;

int bare_pieces(const std::string &preedit) {
    std::istringstream pieces(preedit);
    std::string piece;
    int bare = 0;
    while (pieces >> piece) bare += piece.find_first_of("aeiouv") == std::string::npos;
    return bare;
}

void type_with_landings(MsimeSession *s, const std::string &letters, const std::string &near) {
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
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "scattered_rate");
    stop_sentence_clock(fixture.s);
    MsimeSession *s = fixture.s;
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 1) == 1);
    MsimeLanguageModel *model = msime_language_model_open((fixture.dict_dir + "/../model/sc.lm").c_str());
    CHECK(model);
    msime_set_language_model(s, model);

    std::ifstream cases(std::string(MSIME_FIXTURE_DIR) + "/scattered/touches.tsv");
    std::string line;
    int read = 0;
    int scattered = 0;
    int right = 0;
    while (std::getline(cases, line)) {
        ++read;
        std::istringstream fields(line);
        std::string profile, text, letters, near;
        std::getline(fields, profile, '\t');
        std::getline(fields, text, '\t');
        std::getline(fields, letters, '\t');
        std::getline(fields, near, '\t');
        type_with_landings(s, letters, near);
        scattered += bare_pieces(msime_preedit(s)) >= 2;
        right += msime_candidate_count(s) > 0 && text == msime_candidate_text(s, 0);
    }
    std::printf("typed %d scattered %d right %d\n", read, scattered, right);
    CHECK(read == kSentences);
    CHECK(scattered <= kMostScattered);
    CHECK(right >= kFewestRight);
    return report();
}
