#include "msime/lookup/latin_path.h"
#include "support.h"

#include <string>
#include <vector>

using namespace msime;

static std::vector<std::string> quanpin(const std::string &syllable) {
    return {syllable};
}

static std::vector<std::string> coded(const std::string &syllable) {
    if (syllable == "mai") return {"md"};
    if (syllable == "xu") return {"xu"};
    if (syllable == "yi") return {"yi"};
    return {};
}

static std::string shape(const std::string &typed, const std::vector<LatinWord> &words,
                         const TypedCodes &codes = quanpin) {
    const auto path = latin_path(typed, words, codes);
    if (!path) return "-";
    std::string out;
    for (const auto &syllable : path->syllables) out += (out.empty() ? "" : " ") + syllable;
    for (const auto &word : path->words)
        out += " [" + std::to_string(word.start) + "+" + std::to_string(word.cells) + " " + word.text + "]";
    return out;
}

int main() {
    const std::vector<LatinWord> words = {
        {"T恤", {"t", "xu"}, false, 90},   {"梯恤", {"ti", "xu"}, false, 5}, {"T需", {"t", "xu"}, false, 10},
        {"B超", {"b", "chao"}, false, 60}, {"浙E", {"zhe", "e"}, true, 50},
    };

    CHECK(shape("maiyijiantxu", words) == "mai yi jian t xu [3+2 T恤] [3+2 T需]");
    CHECK(shape("mai'txu", words) == "mai t xu [1+2 T恤] [1+2 T需]");
    CHECK(shape("bchaohenhaotxu", words) == "b chao hen hao t xu [0+2 B超] [4+2 T恤] [4+2 T需]");
    CHECK(shape("maizhee", words) == "-");
    CHECK(shape("nihao", words) == "-");
    CHECK(shape("maitixu", words) == "-");
    CHECK(shape("maiyijiantxuq", words) == "-");
    CHECK(shape("maiyijiant", words) == "-");
    CHECK(shape("", words) == "-");
    CHECK(shape("txu", {}) == "-");
    CHECK(shape("mdyitxu", words, coded) == "mai yi t xu [2+2 T恤] [2+2 T需]");

    return report();
}
