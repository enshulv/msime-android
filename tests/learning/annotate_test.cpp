#include "learning/annotate.h"
#include "support.h"

#include <map>
#include <string>
#include <utility>
#include <vector>

using namespace msime::learning;

namespace {

const std::map<std::string, std::vector<std::pair<std::string, int64_t>>> kWords = {
    {"水", {{"shui", 900}}},
    {"杉", {{"shan", 100}}},
    {"重", {{"zhong", 900}, {"chong", 500}}},
    {"庆", {{"qing", 100}}},
    {"重庆", {{"chong'qing", 800}}},
    {"行", {{"hang", 300}, {"xing", 900}}},
    {"长", {{"chang", 100}, {"zhang", 900}}},
    {"中", {{"zhong", 10}}},
    {"国", {{"guo", 10}}},
    {"人", {{"ren", 10}}},
    {"中国", {{"zhong'guo", 50}}},
    {"国人", {{"gui'ren", 90}}},
};

std::vector<std::pair<std::string, int64_t>> readings_of(const std::string &text) {
    const auto found = kWords.find(text);
    return found == kWords.end() ? std::vector<std::pair<std::string, int64_t>>{} : found->second;
}

std::string pinyin_of(const std::string &word) {
    return annotate_pinyin(word, readings_of).value_or("-");
}

const std::map<std::string, std::vector<std::string>> kCodes = {
    {"水", {"ii", "iiii"}}, {"杉", {"set", "seq"}}, {"中", {"k", "khk"}},
    {"国", {"lgyi"}},       {"人", {"w", "wwww"}},  {"民", {"nav"}},
};

std::string wubi_of(const std::string &word) {
    return compose_wubi(word,
                        [](const std::string &character) {
                            const auto found = kCodes.find(character);
                            return found == kCodes.end() ? std::vector<std::string>{} : found->second;
                        })
        .value_or("-");
}

void a_whole_word_takes_its_heaviest_reading() {
    CHECK(pinyin_of("重庆") == "chong'qing");
    CHECK(pinyin_of("行") == "xing");
}

void an_unknown_word_is_cut_into_the_fewest_known_pieces() {
    CHECK(pinyin_of("水杉") == "shui'shan");
    CHECK(pinyin_of("行长") == "xing'zhang");
    CHECK(pinyin_of("水重庆") == "shui'chong'qing");
}

void equal_cuts_prefer_the_heavier_pieces() {
    CHECK(pinyin_of("中国人") == "zhong'gui'ren");
}

void one_unknown_character_fails_the_word() {
    CHECK(pinyin_of("水鿰") == "-");
    CHECK(pinyin_of("") == "-");
}

void wubi_words_take_the_specified_letters_of_the_longest_first_code() {
    CHECK(wubi_of("水") == "iiii");
    CHECK(wubi_of("杉") == "seq");
    CHECK(wubi_of("水杉") == "iise");
    CHECK(wubi_of("中国人") == "klww");
    CHECK(wubi_of("中国人民") == "klwn");
    CHECK(wubi_of("中国水人民") == "klin");
    CHECK(wubi_of("水鿰") == "-");
}

void only_pure_han_text_is_accepted_for_annotation() {
    CHECK(is_han_only("水杉"));
    CHECK(!is_han_only("A股"));
    CHECK(!is_han_only("水 杉"));
    CHECK(!is_han_only(""));
}

} // namespace

int main() {
    a_whole_word_takes_its_heaviest_reading();
    an_unknown_word_is_cut_into_the_fewest_known_pieces();
    equal_cuts_prefer_the_heavier_pieces();
    one_unknown_character_fails_the_word();
    wubi_words_take_the_specified_letters_of_the_longest_first_code();
    only_pure_han_text_is_accepted_for_annotation();
    return report();
}
