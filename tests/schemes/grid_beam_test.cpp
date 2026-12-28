#include "support.h"

#include "schemes/grid_segmentation.h"

#include <string>
#include <vector>

namespace {

std::vector<msime::GridPath> paths_of(const msime::GridSegmenter &segmenter, const msime::Dictionary &dictionary,
                                      const std::string &codes, const std::vector<size_t> &cuts) {
    msime::GridConstraints constraints;
    constraints.input = msime::grid_input(msime::KeyGrid::NineKey, codes, codes);
    constraints.cuts = cuts;
    return segmenter.paths(constraints, dictionary);
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "grid_beam");
    msime::Dictionary dictionary;
    CHECK(dictionary.load(std::string(argv[1]) + "/pinyin.msd"));
    const msime::GridSegmenter segmenter(msime::KeyGrid::NineKey);
    const std::string head = "9426942694269426";
    const std::string chuang = "248264";

    const auto alone = paths_of(segmenter, dictionary, head, {});
    const auto followed = paths_of(segmenter, dictionary, head + chuang, {head.size()});
    CHECK(alone.size() == 24);
    CHECK(followed.size() == 24);
    for (size_t i = 0; i < followed.size() && i < alone.size(); ++i) {
        std::vector<std::string> expected = alone[i].syllables;
        expected.push_back("chuang");
        CHECK(followed[i].syllables == expected);
    }
    return report();
}
