#include "grid_fixture.h"

#include <filesystem>
#include <fstream>

int main() {
    const std::string directory = "grid_listed_neighbouring_key/";
    std::filesystem::create_directories(directory);
    {
        std::ofstream out(directory + "sensitive_words.txt", std::ios::binary);
        out << "喜欢\n";
    }
    const grid_fixture::Words words = {
        {{"wo'men", "我们", 100000}, {"xi", "西", 3000}, {"juan", "卷", 100}, {"xi'huan", "喜欢", 50000}}, {}};
    grid_fixture::Session session(directory + "words", words);
    MsimeSession *s = session.s;
    for (const char key : std::string("9663694")) msime_input_digit(s, key);
    msime_land_next_letter(s, '4', 60);
    for (const char key : std::string("5826")) msime_input_digit(s, key);
    CHECK(msime_candidate_count(s) > 0);
    CHECK(std::string(msime_candidate_text(s, 0)).find("喜欢") == std::string::npos);
    msime_set_scheme(s, 1);
    msime_clear(s);
    for (const char key : std::string("womfxi")) msime_input_letter(s, key);
    msime_land_next_letter(s, 'h', 60);
    for (const char key : std::string("jr")) msime_input_letter(s, key);
    CHECK(msime_candidate_count(s) > 0);
    CHECK(std::string(msime_candidate_text(s, 0)).find("喜欢") == std::string::npos);
    return report();
}
