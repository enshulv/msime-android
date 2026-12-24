#include "schemes/helpcode_split.h"

#include "msime/schemes/shuangpin.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

namespace msime {

HelpcodeSplit split_helpcode(const Query &query, std::string &pinyin) {
    HelpcodeSplit split;
    pinyin = query.raw;
    const SessionOptions &options = query.options;
    const HelpcodeTable *table = query.resources.helpcode;
    const std::string &display = query.display_raw;
    if (!options.helpcode_enabled || !table || !table->loaded() || display.empty() ||
        (options.scheme != InputScheme::Quanpin && options.scheme != InputScheme::Shuangpin)) {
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
    std::string pinyin_part = query.raw.substr(0, n - upper);
    bool complete = false;
    if (!pinyin_part.empty()) {
        if (options.scheme == InputScheme::Quanpin) {
            complete = is_complete_pinyin_input(pinyin_part);
        } else {
            auto decoded = shuangpin_decode(shuangpin_profile(options.shuangpin), pinyin_part);
            complete = decoded.complete && !decoded.readings.empty() && !decoded.readings.front().empty();
        }
    }
    if (complete) {
        pinyin = pinyin_part;
        split.code = to_lower_ascii(display.substr(n - upper));
        split.active = true;
    }
    return split;
}

} // namespace msime
