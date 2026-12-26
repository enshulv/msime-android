#include "query/japanese_input.h"

#include "msime/kana.h"
#include "msime/types/mode_guide.h"
#include "msime/types/scheme_traits.h"
#include "msime/utf8.h"

namespace msime {

namespace {

constexpr char kGuide = letter_of(Guide::Japanese);
constexpr const char *kLongMark = "ー";
constexpr const char *kSmallTsu = "っ";

bool led_by_guide(const SessionOptions &options, const CompositionView &composition) {
    return options.r_mode && composition.origin != CompositionOrigin::Grid &&
           composition.origin != CompositionOrigin::AsTyped && !composition.segmented && !composition.keys.empty() &&
           composition.literal().front() == kGuide;
}

bool by_kana(const SessionOptions &options) {
    return options.japanese_edit_by_kana || kana_direct(options);
}

struct Head {
    std::string keys;
    size_t offset = 0;
};

Head head_of(const SessionOptions &options, const CompositionView &composition, size_t prefix) {
    std::string body = composition.literal().substr(prefix);
    if (composition.caret == kCaretAtEnd) {
        const size_t length = body.size();
        return {std::move(body), length};
    }
    const auto caret = static_cast<size_t>(composition.caret);
    if (!by_kana(options)) {
        const size_t offset = std::min(caret, body.size());
        return {std::move(body), offset};
    }
    KanaSplit split = split_kana(body, caret);
    return {std::move(split.keys), split.offset};
}

std::string render(const std::vector<KanaSyllable> &syllables, size_t shown, JapanesePreeditStyle style) {
    std::string out;
    bool glued = true;
    for (size_t i = 0; i < shown; ++i) {
        const KanaSyllable &part = syllables[i];
        const bool open_n = i + 1 == syllables.size() && to_lower_ascii(part.spelling) == "n";
        if (style == JapanesePreeditStyle::Kana) {
            out += part.pending || open_n ? part.spelling : part.kana;
            continue;
        }
        const bool mark = part.kana == kLongMark;
        if (style == JapanesePreeditStyle::Segmented && !glued && !mark) out += '\'';
        out += part.spelling;
        glued = mark || (part.kana == kSmallTsu && part.spelling.size() == 1);
    }
    return out;
}

std::string marker(size_t prefix, const std::string &body, JapanesePreeditStyle style) {
    if (prefix == 0) return {};
    std::string out(1, kGuide);
    if (style != JapanesePreeditStyle::Raw && !body.empty()) out += '\'';
    return out;
}

} // namespace

bool kana_direct(const SessionOptions &options) {
    return options.mode == InputMode::Japanese && options.japanese_schema == JapaneseSchema::JisKana;
}

std::string literal_of(const SessionOptions &options, const Composition &composition) {
    const CompositionView view = composition.view();
    if (!kana_direct(options) || view.keys.empty() || !japanese_prefix(options, view)) return composition.literal();
    const RomajiResult read = romaji_to_hiragana(view.literal());
    return std::string(view.chosen) + read.kana + read.pending;
}

std::optional<size_t> japanese_prefix(const SessionOptions &options, const CompositionView &composition) {
    const bool guided = led_by_guide(options, composition);
    if (options.mode == InputMode::Japanese) return guided ? std::nullopt : std::optional<size_t>(0);
    const bool offered = traits_of(options.scheme).letter_modes;
    if (options.mode == InputMode::Chinese && offered && guided) return 1;
    return std::nullopt;
}

bool temporary_chinese(const SessionOptions &options, const CompositionView &composition) {
    return options.mode == InputMode::Japanese && led_by_guide(options, composition);
}

std::optional<size_t> japanese_hold(const SessionOptions &options, const CompositionView &composition) {
    if (temporary_chinese(options, composition)) return 1;
    return japanese_prefix(options, composition);
}

CompositionEdit japanese_edit(const SessionOptions &options, const CompositionView &composition) {
    const auto prefix = japanese_prefix(options, composition);
    if (!prefix) return {EditUnit::Letter, temporary_chinese(options, composition) ? size_t{1} : size_t{0}};
    return {by_kana(options) ? EditUnit::Kana : EditUnit::Letter, *prefix};
}

JapaneseReading japanese_reading(const SessionOptions &options, const CompositionView &composition, size_t prefix) {
    const Head head = head_of(options, composition, prefix);
    JapaneseReading out;
    out.keys = to_lower_ascii(head.keys.substr(0, head.offset));
    out.consumed_all = static_cast<int>(prefix + head.offset);
    for (const auto &part : parse_romaji(out.keys)) {
        if (part.pending) {
            out.expansions = kana_starting_with(part.spelling);
            break;
        }
        out.kana.push_back(part.kana);
        out.ends.push_back(static_cast<int>(prefix + part.end));
        if (part.boundary) break;
    }
    return out;
}

std::string japanese_preedit(const SessionOptions &options, const CompositionView &composition, size_t prefix,
                             JapanesePreeditStyle style) {
    if (kana_direct(options)) style = JapanesePreeditStyle::Kana;
    const std::string body = head_of(options, composition, prefix).keys;
    const auto syllables = parse_romaji(body);
    return std::string(composition.chosen) + marker(prefix, body, style) + render(syllables, syllables.size(), style);
}

size_t japanese_caret(const SessionOptions &options, const CompositionView &composition, size_t prefix,
                      JapanesePreeditStyle style) {
    if (kana_direct(options)) style = JapanesePreeditStyle::Kana;
    const Head head = head_of(options, composition, prefix);
    const auto syllables = parse_romaji(head.keys);
    size_t shown = 0;
    while (shown < syllables.size() && syllables[shown].begin < head.offset) ++shown;
    return composition.chosen.size() + marker(prefix, head.keys, style).size() + render(syllables, shown, style).size();
}

} // namespace msime
