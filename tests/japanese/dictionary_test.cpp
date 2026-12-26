#include "session_support.h"

#include <fstream>
#include <iterator>

int main() {
    const std::string source = std::string(MSIME_JAPANESE_FIXTURES) + "/J.dat";
    std::ifstream in(source, std::ios::binary);
    const std::string original((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
    CHECK(original.size() > 88);

    const std::string damaged = "japanese_damaged.dat";
    const auto write = [&](const std::string &bytes) {
        std::ofstream out(damaged, std::ios::binary | std::ios::trunc);
        out.write(bytes.data(), static_cast<std::streamsize>(bytes.size()));
    };

    {
        msime::JapaneseDictionary words;
        for (size_t length : {size_t{0}, size_t{7}, size_t{88}, original.size() - 1}) {
            write(original.substr(0, length));
            CHECK(!words.load(damaged));
            CHECK(!words.loaded());
        }
        std::string other = original;
        other[8] = 9;
        write(other);
        CHECK(!words.load(damaged));
        write(original);
        CHECK(words.load(damaged));
    }

    unsigned state = 11;
    const auto next = [&](size_t bound) {
        state = state * 1103515245u + 12345u;
        return static_cast<size_t>(state >> 8) % bound;
    };
    for (int round = 0; round < 1500; ++round) {
        std::string bytes = original;
        const size_t changes = 1 + next(12);
        for (size_t i = 0; i < changes; ++i) {
            const size_t at = 16 + next(round % 2 == 0 ? 64 : bytes.size() - 16);
            bytes[at] = static_cast<char>(next(256));
        }
        write(bytes);
        Japanese jp(nullptr);
        if (!jp.words.load(damaged)) continue;
        for (const char *keys : {"hashi", "k", "kawai", "watashiha"}) jp.retype(keys);
    }
    std::remove(damaged.c_str());
    return report();
}
