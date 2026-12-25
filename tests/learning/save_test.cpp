#include "store_support.h"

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
        const std::string journal = fixture.user_data + "/journal.tsv";

        CHECK(msime_user_add_word(s, "ni", "甲") == 1);
        const std::string first = slurp(journal);
        CHECK(first.find("甲") != std::string::npos);

        type_letters(s, "shijie");
        const std::string chosen = msime_select(s, 1);
        const std::string second = slurp(journal);
        CHECK(second.compare(0, first.size(), first) == 0);
        CHECK(second.find(chosen) != std::string::npos);

        const std::string copy = fixture.user_data + "_killed";
        fs::remove_all(copy);
        fs::copy(fixture.user_data, copy);
        store_test::UserStore killed(copy, store_test::system_files());
        CHECK(killed.state().entries().size() == 2);
        fs::remove_all(copy);
    }
    return report();
}
