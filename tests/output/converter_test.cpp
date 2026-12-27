#include "support.h"

#include "msime/output.h"

#include <filesystem>
#include <fstream>

using msime::Converter;
using msime::Region;

static std::string joined(const std::vector<std::string> &parts) {
    std::string out;
    for (const auto &part : parts) out += part + " ";
    return out;
}

static void copy_without(const std::string &from, const std::string &to, const std::vector<std::string> &missing) {
    std::filesystem::remove_all(to);
    std::filesystem::copy(from, to, std::filesystem::copy_options::recursive);
    for (const auto &name : missing) std::filesystem::remove(to + "/" + name);
}

int main(int argc, char **argv) {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    const std::string tables = std::string(argc > 1 ? argv[1] : "../../app/src/main/assets/dict") + "/../opencc";
    const Converter converter = Converter::load(tables);
    CHECK(converter.available());

    const auto hk = [&](const std::string &word) { return joined(converter.writings(word, Region::HongKong)); };
    const auto tw = [&](const std::string &word) { return joined(converter.writings(word, Region::Taiwan)); };
    CHECK(hk("发") == "發 髮 ");
    CHECK(tw("发") == "發 髮 ");
    CHECK(hk("里面") == "裏面 裡面 ");
    CHECK(tw("里面") == "裡面 裏面 ");
    CHECK(hk("台湾") == "台灣 臺灣 ");
    CHECK(tw("台湾") == "臺灣 台灣 ");
    CHECK(hk("面条") == "麪條 麵條 ");
    CHECK(tw("面条") == "麵條 麪條 ");
    CHECK(hk("头发") == "頭髮 ");
    CHECK(tw("干燥") == "乾燥 ");
    CHECK(tw("坯").find("坏") == std::string::npos);

    CHECK(converter.traditional("头发", Region::Taiwan) == "頭髮");
    CHECK(converter.traditional("里面", Region::Taiwan) == "裡面");
    CHECK(converter.traditional("里面", Region::HongKong) == "裏面");
    CHECK(converter.traditional("我的头发很干燥", Region::Taiwan) == "我的頭髮很乾燥");
    CHECK(converter.traditional("abc 123，", Region::Taiwan) == "abc 123，");
    CHECK(converter.traditional("", Region::Taiwan).empty());
    CHECK(converter.traditional("\xEF\xA4\x80", Region::Taiwan) == "豈");
    CHECK(converter.simplified("頭髮裡面") == "头发里面");

    CHECK(msime::region_for_country("HK") == Region::HongKong);
    CHECK(msime::region_for_country("MO") == Region::HongKong);
    CHECK(msime::region_for_country("TW") == Region::Taiwan);
    CHECK(msime::region_for_country("") == Region::Taiwan);

    {
        const std::string dir = "converter_no_phrases";
        copy_without(tables, dir, {"STPhrases.txt", "STPhrases_GeneratedFromRegionalPhrases.txt"});
        const Converter partial = Converter::load(dir);
        CHECK(partial.traditional("头发", Region::Taiwan) == "頭發");
        std::filesystem::remove_all(dir);
    }
    {
        const std::string dir = "converter_no_characters";
        copy_without(tables, dir, {"STCharacters.txt"});
        const Converter none = Converter::load(dir);
        CHECK(!none.available());
        CHECK(none.traditional("头发", Region::Taiwan) == "头发");
        CHECK(joined(none.writings("发", Region::Taiwan)) == "发 ");
        std::filesystem::remove_all(dir);
    }
    {
        const std::string dir = "converter_no_region";
        copy_without(tables, dir, {"TWVariants.txt", "TWVariantsPhrases.txt"});
        const Converter standard = Converter::load(dir);
        CHECK(standard.traditional("里面", Region::Taiwan) == "裏面");
        std::filesystem::remove_all(dir);
    }
    {
        const Converter absent = Converter::load("no-such-directory");
        CHECK(!absent.available());
        CHECK(absent.traditional("头发", Region::Taiwan) == "头发");
        CHECK(Converter{}.traditional("头发", Region::Taiwan) == "头发");
    }
    return report();
}
