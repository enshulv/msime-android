#include "msime/output.h"

#include "msime/utf8.h"

#include <algorithm>

namespace msime {

namespace {

constexpr std::string_view kKeptAsWritten[] = {source::kEnglish, source::kRaw,      source::kSymbol,     source::kEmoji,
                                               source::kKaomoji, source::kDateTime, source::kQuickPhrase};
constexpr std::string_view kKeptHalfWidth[] = {source::kQuickPhrase, source::kKaomoji};

template <size_t Count> bool listed(const std::string_view (&list)[Count], const std::string &name) {
    return std::find(std::begin(list), std::end(list), name) != std::end(list);
}

bool takes_word_rules(const Candidate &candidate, const OutputRules &rules) {
    return rules.mode == InputMode::Chinese && rules.scheme != InputScheme::Zhuyin &&
           !listed(kKeptAsWritten, candidate.source);
}

bool is_half_width_word_char(uint32_t cp) {
    return cp < 0x80 && (is_ascii_letter(static_cast<char>(cp)) || is_ascii_digit(static_cast<char>(cp)));
}

std::string space_within_word(const std::string &text) {
    std::u32string out;
    for (const char32_t cp : utf8_to_utf32(text)) {
        if (!out.empty() && ((is_han(out.back()) && is_half_width_word_char(cp)) ||
                             (is_half_width_word_char(out.back()) && is_han(cp))))
            out.push_back(U' ');
        out.push_back(cp);
    }
    return utf32_to_utf8(out);
}

bool is_kana(char32_t cp) {
    return (cp >= 0x3041 && cp <= 0x309F) || (cp >= 0x30A1 && cp <= 0x30FA) || (cp >= 0x31F0 && cp <= 0x31FF) ||
           (cp >= 0xFF66 && cp <= 0xFF9F && cp != 0xFF70);
}

bool widens(const OutputRules &rules) {
    return rules.full_width && rules.mode != InputMode::English;
}

} // namespace

OutputRules output_rules(const SessionOptions &options, const Converter *converter, Region region) {
    return {converter,
            region,
            options.traditional,
            options.chinese_ascii_spacing,
            options.chinese_ascii_spacing_within_word,
            options.full_width,
            options.mode,
            options.scheme};
}

std::string display_text(const Candidate &candidate, const OutputRules &rules) {
    std::string text = candidate.text;
    if (takes_word_rules(candidate, rules)) {
        if (rules.traditional && rules.converter) text = rules.converter->traditional(text, rules.region);
        if (rules.spacing && rules.spacing_within_word && candidate.source != source::kVMode)
            text = space_within_word(text);
    }
    if (widens(rules) && !listed(kKeptHalfWidth, candidate.source)) text = to_fullwidth(text);
    return text;
}

std::string keyed_text(std::string_view text, const OutputRules &rules) {
    return widens(rules) ? to_fullwidth(text) : std::string(text);
}

std::string convert_text(std::string_view text, const OutputRules &rules) {
    const std::u32string points = utf8_to_utf32(text);
    if (!rules.traditional || !rules.converter || std::any_of(points.begin(), points.end(), is_kana))
        return std::string(text);
    return rules.converter->traditional(text, rules.region);
}

std::string ShownText::of(const Candidate &candidate, const SessionOptions &options) const {
    return display_text(candidate, output_rules(options, &converter, region));
}

std::string ShownText::of_word(const std::vector<Candidate> &shown, const SessionOptions &options,
                               const std::string &word) const {
    for (const auto &candidate : shown) {
        if (candidate.text == word) return of(candidate, options);
    }
    return word;
}

std::string ShownText::keyed(std::string_view text, const SessionOptions &options) const {
    return keyed_text(text, output_rules(options, &converter, region));
}

std::string ShownText::converted(std::string_view text, const SessionOptions &options) const {
    return convert_text(text, output_rules(options, &converter, region));
}

std::string ShownText::stored(const std::vector<Candidate> &shown, const SessionOptions &options,
                              const std::string &displayed) const {
    for (const auto &candidate : shown) {
        if (of(candidate, options) == displayed) return candidate.text;
    }
    return displayed;
}

} // namespace msime
