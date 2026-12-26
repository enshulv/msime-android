#include "support.h"

#include <filesystem>

int main(int argc, char **argv) {
    namespace fs = std::filesystem;
    const std::string dict = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
    fs::remove_all("upgraded_userdata");
    fs::create_directories("upgraded_userdata");
    fs::copy_file(MSIME_FIXTURE_DIR "/published_userdata/journal.tsv", "upgraded_userdata/journal.tsv");

    MsimeSession *s = msime_create();
    CHECK(msime_init(s, (dict + "/pinyin.msd").c_str(), (dict + "/english.msd").c_str(), "upgraded_userdata") == 1);
    msime_set_scheme(s, 0);
    CHECK(msime_user_word_count(s) == 4);
    CHECK(msime_quick_phrase_count(s) == 1);

    const auto first = [&](const std::string &letters) {
        msime_clear(s);
        type_letters(s, letters);
        return msime_candidate_count(s) ? std::string(msime_candidate_text(s, 0)) : std::string();
    };
    CHECK(first("shijie") == "时节");
    CHECK(first("gongshi") == "攻势");
    CHECK(first("bvbq") == "phrasehello");

    CHECK(msime_load_wubi_dict(s, (dict + "/wubi86.msd").c_str()) == 1);
    msime_set_scheme(s, 3);
    CHECK(first("khlg") == "跑车");

    msime_destroy(s);
    fs::remove_all("upgraded_userdata");
    return report();
}
