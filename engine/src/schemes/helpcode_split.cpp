#include "schemes/helpcode_split.h"

#include "msime/utf8.h"

namespace msime {

HelpcodeSplit split_helpcode(const Query &query, const Scheme &scheme, std::string &pinyin) {
    HelpcodeSplit split;
    pinyin = query.composition.keys;
    const HelpcodeTable *table = query.resources.helpcode;
    const std::string &display = query.composition.typed;
    if (!query.options.helpcode_enabled || !table || !table->loaded() || display.empty() || !query.traits.helpcode) {
        return split;
    }
    const size_t n = display.size();
    size_t upper = 0;
    while (upper < 2 && upper < n) {
        const char ch = display[n - 1 - upper];
        if (ch >= 'A' && ch <= 'Z')
            ++upper;
        else
            break;
    }
    if (upper == 0 || upper >= n) return split;
    std::string pinyin_part = query.composition.keys.substr(0, n - upper);
    if (!pinyin_part.empty() && scheme.completes(pinyin_part, query.options)) {
        pinyin = pinyin_part;
        split.code = to_lower_ascii(display.substr(n - upper));
        split.active = true;
    }
    return split;
}

} // namespace msime
