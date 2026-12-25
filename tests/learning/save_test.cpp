#include "support.h"

#include <filesystem>
#include <fstream>
#include <iterator>

static std::string slurp(const std::string &path) {
    std::ifstream in(path, std::ios::binary);
    return {std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
}

int main(int argc, char **argv) {
    namespace fs = std::filesystem;
    {
        Fixture fixture(argc, argv, "save");
        MsimeSession *s = fixture.s;
        const std::string path = fixture.user_dict;
        const std::string kept = path + ".kept";
        const std::string temporary = path + ".tmp";
        fs::remove(kept);
        fs::remove_all(temporary);

        CHECK(msime_user_add_word(s, "ni", "甲") == 1);
        const std::string first = slurp(path);
        CHECK(first.find("甲") != std::string::npos);

        fs::create_hard_link(path, kept);
        msime_user_add_word(s, "ni", "乙");
        CHECK(slurp(kept) == first);
        CHECK(slurp(path).find("乙") != std::string::npos);
        CHECK(!fs::exists(temporary));

        const std::string second = slurp(path);
        fs::create_directory(temporary);
        msime_user_add_word(s, "ni", "丙");
        CHECK(slurp(path) == second);

        fs::remove_all(temporary);
        msime_save_user_dictionary(s);
        CHECK(slurp(path).find("丙") != std::string::npos);

        fs::remove(path);
        msime_save_user_dictionary(s);
        CHECK(!fs::exists(path));

        type_letters(s, "ni");
        msime_select(s, 0);
        fs::remove(path);
        msime_save_user_dictionary(s);
        CHECK(fs::exists(path));
        fs::remove(kept);
    }
    return report();
}
