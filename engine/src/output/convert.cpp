#include "msime/output.h"

#include "msime/utf8.h"

namespace msime {

namespace {

struct CharMapEntry {
    uint32_t from;
    uint32_t to;
};

#include "trad_data.inc"

uint32_t lookup_char_map(const CharMapEntry *table, size_t count, uint32_t cp) {
    size_t low = 0, high = count;
    while (low < high) {
        size_t mid = (low + high) / 2;
        if (table[mid].from == cp) return table[mid].to;
        if (table[mid].from < cp)
            low = mid + 1;
        else
            high = mid;
    }
    return cp;
}

std::string map_text(std::string_view text, const CharMapEntry *table, size_t count) {
    std::u32string cps = utf8_to_utf32(text);
    for (auto &cp : cps) cp = lookup_char_map(table, count, cp);
    return utf32_to_utf8(cps);
}

} // namespace

std::string to_fullwidth(std::string_view text) {
    std::u32string cps = utf8_to_utf32(text);
    std::u32string out;
    for (uint32_t cp : cps) {
        if (cp == ' ')
            out.push_back(0x3000);
        else if (cp >= '!' && cp <= '~')
            out.push_back(cp + 0xFEE0);
        else
            out.push_back(cp);
    }
    return utf32_to_utf8(out);
}

std::string to_halfwidth(std::string_view text) {
    std::u32string cps = utf8_to_utf32(text);
    std::u32string out;
    for (uint32_t cp : cps) {
        if (cp == 0x3000)
            out.push_back(' ');
        else if (cp >= 0xFF01 && cp <= 0xFF5E)
            out.push_back(cp - 0xFEE0);
        else
            out.push_back(cp);
    }
    return utf32_to_utf8(out);
}

std::string to_traditional(std::string_view text) {
    return map_text(text, kSimplifiedToTraditional,
                    sizeof(kSimplifiedToTraditional) / sizeof(kSimplifiedToTraditional[0]));
}

std::string to_simplified(std::string_view text) {
    return map_text(text, kTraditionalToSimplified,
                    sizeof(kTraditionalToSimplified) / sizeof(kTraditionalToSimplified[0]));
}

} // namespace msime
