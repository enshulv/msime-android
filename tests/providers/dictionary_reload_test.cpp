#include "support.h"

#include <cstdint>
#include <fstream>

static void put(std::ofstream &out, std::uint32_t value, int bytes) {
    for (int i = 0; i < bytes; ++i) out.put(static_cast<char>((value >> (8 * i)) & 0xff));
}

static void put_text(std::ofstream &out, const std::string &text) {
    put(out, static_cast<std::uint32_t>(text.size()), 2);
    out << text;
}

static void write_word(std::ofstream &out, const std::string &key, const std::string &value) {
    put_text(out, key);
    put_text(out, "");
    put_text(out, value);
    put(out, 1000, 4);
}

static void write_english(const std::string &path, const std::string &value, int fillers) {
    std::ofstream out(path, std::ios::binary);
    out << "MSIME_D1";
    put(out, 2, 4);
    put(out, static_cast<std::uint32_t>(fillers + 1), 4);
    for (int i = 0; i < fillers; ++i) write_word(out, "bb", "filler" + std::to_string(i));
    write_word(out, "qqzzqq", value);
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "reload");
        MsimeSession *s = fixture.s;
        const std::string pinyin = fixture.dict_dir + "/pinyin.dict";
        const std::string first = "reload_first.dict";
        const std::string second = "reload_second.dict";
        write_english(first, "Before", 0);
        write_english(second, "After", 200);

        CHECK(msime_init(s, pinyin.c_str(), first.c_str(), "") == 1);
        msime_set_scheme(s, 2);
        type_digits(s, "779977");
        CHECK(has_candidate(s, "Before"));

        CHECK(msime_init(s, pinyin.c_str(), second.c_str(), "") == 1);
        CHECK(has_candidate(s, "After"));
        CHECK(!has_candidate(s, "Before"));

        std::remove(first.c_str());
        std::remove(second.c_str());
    }
    return report();
}
