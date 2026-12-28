#include "msime/capi/dictionary.h"
#include "support.h"

#include <string>

namespace {

constexpr int kPinyinKind = 0;
constexpr int kLatinKind = 5;

void add(MsimeSession *s, const char *word, const char *reading, long long weight) {
    const std::string reply = msime_dictionary_save(s, kLatinKind, nullptr, nullptr, word, reading, weight);
    CHECK(reply.substr(0, reply.find('\t')) == "0");
}

std::string exported(MsimeSession *s) {
    return msime_dictionary_export(s, kLatinKind);
}

std::string imported(MsimeSession *s, const std::string &content) {
    return msime_dictionary_import(s, kLatinKind, content.c_str(), 0);
}

} // namespace

int main(int argc, char **argv) {
    std::string file;
    {
        Fixture fixture(argc, argv, "latin_transfer_out");
        add(fixture.s, "T恤", "t xu", 10);
        add(fixture.s, "卡拉OK", "ka la o k", 1000);
        file = exported(fixture.s);
    }
    CHECK(file.find("T恤\t") != std::string::npos);
    CHECK(file.find("卡拉OK\t") != std::string::npos);
    {
        Fixture fixture(argc, argv, "latin_transfer_in");
        CHECK(imported(fixture.s, file) == "1\t2\t0");
        CHECK(exported(fixture.s) == file);
        CHECK(std::string(msime_dictionary_export(fixture.s, kPinyinKind)).empty());
    }
    {
        Fixture fixture(argc, argv, "latin_transfer_forms");
        CHECK(imported(fixture.s, "B超\nT恤\tt xù\n") == "1\t2\t0");
        const std::string listed = exported(fixture.s);
        CHECK(listed.find("B超\tb'chao\t10\n") != std::string::npos);
        CHECK(listed.find("T恤\tt'xu\t10\n") != std::string::npos);
        CHECK(imported(fixture.s, "水杉\tshui'shan\t5\n").substr(0, 6) == "1\t0\t0\n");
    }
    {
        Fixture fixture(argc, argv, "latin_transfer_reasons");
        const std::string listed = imported(fixture.s, "3D打印\t\n恤T\tt xu\tx\nT恤\tk xu\nA方案\tafangan\n");
        CHECK(listed == "1\t0\t0\n2\t3\t恤T\tt xu\tx\n1\t21\t3D打印\t\n3\t22\tT恤\tk xu\n4\t23\tA方案\tafangan");
    }
    return report();
}
