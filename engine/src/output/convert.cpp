#include "msime/output.h"

#include "msime/utf8.h"

namespace msime {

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

} // namespace msime
