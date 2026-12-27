#include "language_support.h"

#include "msime/lookup/lattice.h"

#include <algorithm>

using namespace msime;

namespace {

constexpr int kCorrectedWeight = 1000000;
constexpr int kCommonEnough = kCorrectedWeight / 1000;

std::vector<std::string> ranked(const std::string &input, std::vector<DictionaryEntry> words) {
    words.push_back({"shang", "上", kCorrectedWeight});
    write_dictionary("abbreviation_yield.dict", words);
    Dictionary dict;
    CHECK(dict.load("abbreviation_yield.dict"));
    std::remove("abbreviation_yield.dict");
    UserDictionary user;
    DecodeOptions options;
    options.correction.neighbor = true;
    options.correction.deletion = true;
    std::vector<Candidate> found = decode_quanpin(input, dict, user, options);
    std::stable_sort(found.begin(), found.end(), [](const Candidate &a, const Candidate &b) {
        if (a.whole != b.whole) return a.whole > b.whole;
        return a.score > b.score;
    });
    std::vector<std::string> texts;
    for (const auto &candidate : found) texts.push_back(candidate.text);
    return texts;
}

bool starts_with(const std::vector<std::string> &texts, const std::vector<std::string> &head) {
    return texts.size() >= head.size() && std::equal(head.begin(), head.end(), texts.begin());
}

} // namespace

int main() {
    CHECK(starts_with(ranked("shabg", {{"sha'bu'guo", "傻不过", kCommonEnough}}), {"傻不过", "上"}));
    CHECK(starts_with(ranked("shabg", {{"sha'bu'guo", "傻不过", kCommonEnough * 50}}), {"傻不过", "上"}));
    CHECK(starts_with(ranked("shabg", {{"sha'bu'guo", "傻不过", kCommonEnough - 1}}), {"上", "傻不过"}));
    CHECK(starts_with(ranked("shabg", {{"sha'bi'gun", "傻逼滚", 300}, {"sha'bu'guo", "傻不过", 900}}),
                      {"上", "傻不过", "傻逼滚"}));
    CHECK(starts_with(ranked("shng", {{"shang'na'ge", "上哪个", 1}}), {"上哪个", "上"}));
    return report();
}
