#include "support.h"

#include "../../app/src/main/cpp/candidate_entry.h"

#include <fstream>
#include <iterator>

int main(int argc, char **argv) {
    const std::string dict = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
    std::ifstream in(dict + "/../../../test/resources/golden/candidate-entry.txt", std::ios::binary);
    const std::string expected{std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
    const std::string written = msime::candidate_entry("你好", "ni'hao", "quanpin", 5) + "\n" +
                                msime::candidate_entry("𠮷野😀", "", "cloud", 0) + "\n";
    CHECK(!expected.empty());
    CHECK(written == expected);
    return report();
}
