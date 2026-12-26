#include "msime/output.h"

#include "msime/types/scheme_traits.h"
#include "msime/utf8.h"

#include <algorithm>
#include <unordered_map>
#include <unordered_set>

namespace msime {

namespace {

bool takes_word_rules(const Candidate &candidate, const OutputRules &rules) {
    return rules.mode == InputMode::Chinese && !traits_of(rules.scheme).spells_zhuyin &&
           candidate.source.traits().script != Script::AsWritten;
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

namespace {

std::string laid_out(std::string text, const Candidate &candidate, const OutputRules &rules) {
    if (takes_word_rules(candidate, rules) && rules.spacing && rules.spacing_within_word &&
        candidate.source.traits().spacing == Spacing::Spaced)
        text = space_within_word(text);
    if (widens(rules) && candidate.source.traits().width == Width::Widens) text = to_fullwidth(text);
    return text;
}

bool converts(const Candidate &candidate, const OutputRules &rules) {
    return takes_word_rules(candidate, rules) && rules.traditional && rules.converter && rules.converter->available();
}

size_t owner_of(const std::string &writing, const std::vector<size_t> &claimants, const std::vector<Candidate> &words,
                const Converter &converter) {
    std::vector<size_t> characters;
    for (const size_t word : claimants) {
        if (utf8_char_count(words[word].text) == 1) characters.push_back(word);
    }
    const std::string back = characters.size() > 1 ? converter.simplified(writing) : writing;
    for (const size_t word : claimants) {
        if (words[word].text == back) return word;
    }
    return claimants.front();
}

} // namespace

std::string display_text(const Candidate &candidate, const OutputRules &rules) {
    std::string text = candidate.text;
    if (converts(candidate, rules)) text = rules.converter->traditional(text, rules.region);
    return laid_out(std::move(text), candidate, rules);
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

std::vector<Listed> ShownText::listing(const std::vector<Candidate> &words, const SessionOptions &options,
                                       const std::function<std::string(const Candidate &)> &remembered) const {
    const OutputRules rules = output_rules(options, &converter, region);
    std::vector<Listed> out;
    std::unordered_map<std::string, std::vector<size_t>> claims;
    for (size_t word = 0; word < words.size(); ++word) {
        const Candidate &candidate = words[word];
        if (!converts(candidate, rules)) {
            out.push_back({word, display_text(candidate, rules), candidate.text, true});
            continue;
        }
        std::vector<std::string> writings = converter.writings(candidate.text, region);
        const std::string standard = writings.front();
        if (candidate.source.traits().script != Script::EveryWriting) writings.resize(1);
        if (writings.size() > 1) {
            const auto chosen = std::find(writings.begin(), writings.end(), remembered(candidate));
            if (chosen != writings.end()) std::rotate(writings.begin(), chosen, chosen + 1);
        }
        for (auto &writing : writings) {
            std::string text = laid_out(writing, candidate, rules);
            claims[text].push_back(word);
            const bool usual = writing == standard;
            out.push_back({word, std::move(text), std::move(writing), usual});
        }
    }
    if (claims.empty()) return out;
    std::unordered_set<std::string> taken;
    const auto duplicate = [&](const Listed &entry) {
        const auto claimed = claims.find(entry.text);
        if (claimed == claims.end()) return false;
        return owner_of(entry.text, claimed->second, words, converter) != entry.word ||
               !taken.insert(entry.text).second;
    };
    out.erase(std::remove_if(out.begin(), out.end(), duplicate), out.end());
    return out;
}

std::string ShownText::of_word(const std::vector<Candidate> &words, const std::string &word) const {
    for (const auto &entry : listed(words)) {
        if (words[entry.word].text == word) return entry.text;
    }
    return word;
}

std::string ShownText::keyed(std::string_view text, const SessionOptions &options) const {
    return keyed_text(text, output_rules(options, &converter, region));
}

std::string ShownText::simplified_word(const std::string &word, const SessionOptions &options) const {
    if (!options.traditional) return word;
    const std::string simplified = converter.simplified(word);
    const bool same = converter.traditional(simplified, region) == converter.traditional(word, region);
    return same ? simplified : word;
}

std::string ShownText::converted(std::string_view text, const SessionOptions &options) const {
    return convert_text(text, output_rules(options, &converter, region));
}

std::string ShownText::stored(const std::vector<Candidate> &words, const std::string &displayed) const {
    for (const auto &entry : listed(words)) {
        if (entry.text == displayed) return words[entry.word].text;
    }
    return displayed;
}

} // namespace msime
