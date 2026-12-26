#include "support.h"
#include "util/murmur_hash.hh"

#include <cstring>
#include <string>

namespace {

struct Known {
    const char *text;
    uint64_t wide;
    uint64_t narrow;
};

constexpr Known kKnown[] = {
    {"", 0x0ULL, 0x0ULL},
    {"a", 0x71717d2d36b6b11ULL, 0x716e41e3dff50b85ULL},
    {"msime", 0xae4fc43a202a2fd3ULL, 0x96d718dd16491677ULL},
    {"12345678", 0x758f67d162b2d202ULL, 0x68a0974c2c9849e8ULL},
    {"中华人民共和国", 0x6ed3f7271243f005ULL, 0x8766e25a249a8899ULL},
};

} // namespace

int main() {
    for (const Known &known : kKnown) {
        const size_t length = std::strlen(known.text);
        for (size_t offset = 0; offset < sizeof(uint64_t); ++offset) {
            alignas(uint64_t) char buffer[64] = {};
            std::memcpy(buffer + offset, known.text, length);
            CHECK(util::MurmurHash64A(buffer + offset, length) == known.wide);
            CHECK(util::MurmurHash64B(buffer + offset, length) == known.narrow);
        }
    }
    return report();
}
