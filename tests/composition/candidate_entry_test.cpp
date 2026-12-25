#include "support.h"

#include "../../app/src/main/cpp/candidate_entry.h"

#include <fstream>
#include <iterator>

int main(int argc, char **argv) {
    const std::string dict = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
    std::ifstream in(dict + "/../../../test/resources/golden/candidate-entry.txt", std::ios::binary);
    const std::string expected{std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
    std::vector<std::string> fields;
    msime::append_candidate_fields(fields, "你好", "ni'hao", "quanpin", 5, false);
    msime::append_candidate_fields(fields, "𠮷野😀",
                                   "a\x1f"
                                   "b",
                                   "cloud", 0, true);
    std::string written;
    for (const auto &field : fields) written += field + "\n";
    CHECK(!expected.empty());
    CHECK(written == expected);
    return report();
}
