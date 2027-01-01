#include "modes/typed_spellings.h"

#include "msime/shuangpin/tables.h"
#include "msime/types/scheme_traits.h"
#include "msime/utf8.h"

namespace msime {

namespace {

ShuangpinDecode decode(const SessionOptions &options, std::string_view code) {
    return shuangpin_decode(shuangpin_profile(options.shuangpin), std::string(code));
}

} // namespace

std::vector<std::string> full_pinyin_of(const SessionOptions &options, std::string_view code) {
    std::vector<std::string> out;
    if (!traits_of(options.scheme).shuangpin_codes) return out;
    const ShuangpinDecode decoded = decode(options, code);
    if (!decoded.partial_key.empty()) return out;
    for (const auto &reading : decoded.readings) out.push_back(join(reading, ""));
    return out;
}

std::vector<std::string> open_pinyin_of(const SessionOptions &options, std::string_view code) {
    std::vector<std::string> out;
    if (!traits_of(options.scheme).shuangpin_codes) return out;
    const ShuangpinDecode decoded = decode(options, code);
    if (decoded.partial_key.empty()) return out;
    std::string initial = decoded.partial_key;
    for (const auto &[name, key] : shuangpin_profile(options.shuangpin).initials) {
        if (key == decoded.partial_key && name.size() > 1) initial = name;
    }
    if (decoded.readings.empty()) return code == decoded.partial_key ? std::vector{initial} : out;
    for (const auto &reading : decoded.readings) out.push_back(join(reading, "") + initial);
    return out;
}

TypedSpellings typed_spellings(const SessionOptions &options, std::string_view code) {
    const std::string typed(code);
    if (!traits_of(options.scheme).shuangpin_codes) return {{typed}, {typed}};
    TypedSpellings out{{typed}, full_pinyin_of(options, code)};
    for (const auto &pinyin : out.preferred) out.all.push_back(pinyin);
    for (auto &pinyin : open_pinyin_of(options, code)) out.all.push_back(std::move(pinyin));
    return out;
}

} // namespace msime
