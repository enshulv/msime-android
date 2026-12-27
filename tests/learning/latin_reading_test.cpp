#include "learning/latin_reading.h"
#include "support.h"

#include <string>

using namespace msime::learning;

static std::string read(const std::string &word, const std::string &typed) {
    const LatinReading reading = read_latin_word(word, typed);
    if (reading.error == LatinError::None) return reading.stored;
    return "!" + std::to_string(static_cast<int>(reading.error));
}

static std::string error(LatinError value) {
    return "!" + std::to_string(static_cast<int>(value));
}

int main() {
    std::string ambiguous, syllables;
    for (int i = 0; i < 31; ++i) ambiguous += "了";
    for (int i = 0; i < 16; ++i) syllables += "liao";
    CHECK(read(ambiguous + "B", syllables + "b") == error(LatinError::Ambiguous));
    CHECK(read("T恤", "t" + std::string(250, ' ') + "xu") == error(LatinError::Mismatch));
    CHECK(read("T恤", "t'xu") == "t'xu");
    CHECK(read("T恤", "T xu") == "t'xu");
    CHECK(read("T恤", "txu") == "t'xu");
    CHECK(read("T恤", "T xu4") == "t'xu");
    CHECK(read("卡拉OK", "kǎ'lā'OK") == "ka'la'o'k");
    CHECK(read("卡拉OK", "ka la o k") == "ka'la'o'k");
    CHECK(read("PPT模板", "PPT mo ban") == "p'p't'mo'ban");
    CHECK(read("绿V", "lǜ V") == "lv'v");
    CHECK(read("A方案", "a fangan") == error(LatinError::Ambiguous));
    CHECK(read("A方案", "a fang'an") == "a'fang'an");
    CHECK(read("T恤", "d xu") == error(LatinError::Mismatch));
    CHECK(read("T恤", "t") == error(LatinError::Mismatch));
    CHECK(read("T恤", "t xu xu") == error(LatinError::Mismatch));
    CHECK(read("恤", "xu") == error(LatinError::BadWord));
    CHECK(read("TX", "t x") == error(LatinError::BadWord));
    CHECK(read("3C认证", "c ren zheng") == error(LatinError::BadWord));
    CHECK(read("T 恤", "t xu") == error(LatinError::BadWord));
    CHECK(read(std::string("T") + std::string(31, 'a') + "恤", "t xu") == error(LatinError::BadWord));

    const auto spoken = [](const std::string &hanzi) -> std::string {
        if (hanzi == "恤") return "xu";
        if (hanzi == "模板") return "mo'ban";
        return "";
    };
    CHECK(annotate_latin_word("T恤", spoken).stored == "t'xu");
    CHECK(annotate_latin_word("PPT模板", spoken).stored == "p'p't'mo'ban");
    CHECK(annotate_latin_word("T裇", spoken).error == LatinError::NoReading);
    CHECK(annotate_latin_word("恤", spoken).error == LatinError::BadWord);

    const auto lines =
        parse_latin_import("# comment\n---\nname: x\n...\n词A\tci a\t500\nB超\t\t7\r\nC\n\nD盘\tbad\tx\n");
    CHECK(lines.size() == 4);
    CHECK(lines[0].number == 5);
    CHECK(lines[0].word == "词A");
    CHECK(lines[0].reading == "ci a");
    CHECK(lines[0].weight == 500);
    CHECK(lines[1].word == "B超");
    CHECK(lines[1].reading.empty());
    CHECK(lines[2].word == "C");
    CHECK(!lines[2].weight);
    CHECK(!lines[3].weight);

    CHECK((ranked_weights({std::nullopt, std::nullopt}) == std::vector<int>{10, 10}));
    CHECK((ranked_weights({5, 5}) == std::vector<int>{10, 10}));
    CHECK((ranked_weights({1, 100, 50, std::nullopt}) == std::vector<int>{10, 1000, 505, 10}));

    CHECK(export_latin_line("T恤", "t'xu", 10) == "T恤\tt'xu\t10\n");
    return report();
}
