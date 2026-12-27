#include "modes/local_mode.h"

#include "msime/shuangpin/tables.h"
#include "msime/utf8.h"

namespace msime {

namespace {

constexpr size_t kMaxCode = 64;

std::string_view code_of(const CompositionView &composition) {
    return std::string_view(composition.keys).substr(1);
}

ShuangpinDecode decode(const Query &query, std::string_view code) {
    return shuangpin_decode(shuangpin_profile(query.options.shuangpin), std::string(code));
}

} // namespace

bool LocalMode::offered(const ModeContext &context) const {
    return context.options.mode == InputMode::Chinese && context.traits.*capability_ && context.options.*enabled_;
}

bool LocalMode::led(const ModeContext &context, const CompositionView &composition) const {
    if (composition.origin == CompositionOrigin::Grid || composition.origin == CompositionOrigin::AsTyped ||
        composition.segmented || composition.keys.empty())
        return false;
    if (!offered(context)) return false;
    const char first = composition.literal().front();
    return first == letter_of(guide_) ||
           (lowercase_guide(context) && composition.keys.front() == (letter_of(guide_) | 0x20));
}

bool LocalMode::engaged(const ModeContext &context, const CompositionView &composition) const {
    if (!led(context, composition)) return false;
    return owns(code_of(composition)) ||
           (composition.keys.size() == 1 && composition.literal().front() == letter_of(guide_));
}

bool LocalMode::releases(const ModeContext &context, const CompositionView &composition, char ch) const {
    return led(context, composition) && gives_up(code_of(composition), ch);
}

std::optional<KeyAction> LocalMode::key(const ModeContext &context, const CompositionView &composition, char ch) const {
    if (!led(context, composition)) return std::nullopt;
    const std::string_view code = code_of(composition);
    if (code.size() < kMaxCode && takes(context, code, ch)) return KeyAction::Accept;
    if (owns(code)) return KeyAction::Reject;
    return std::nullopt;
}

std::optional<size_t> LocalMode::pick(const ModeContext &context, const CompositionView &composition,
                                      const std::vector<Candidate> &candidates, char ch) const {
    if (!engaged(context, composition) || takes(context, code_of(composition), ch)) return std::nullopt;
    return choose(code_of(composition), candidates, ch);
}

std::optional<std::string> LocalMode::preedit(const ModeContext &context, const CompositionView &composition) const {
    if (!engaged(context, composition)) return std::nullopt;
    return composition.literal();
}

std::optional<SpaceAction> LocalMode::space(const ModeContext &context, const CompositionView &composition,
                                            const std::vector<Candidate> &candidates) const {
    if (!engaged(context, composition)) return std::nullopt;
    return candidates.empty() ? SpaceAction::CommitRaw : SpaceAction::SelectFirst;
}

std::optional<SpaceAction> LocalMode::enter(const ModeContext &context, const CompositionView &composition,
                                            const std::vector<Candidate> &candidates) const {
    if (!engaged(context, composition)) return std::nullopt;
    return confirm(candidates);
}

bool LocalMode::query(const Query &query, std::vector<Candidate> &out) const {
    const ModeContext context{query.options, query.traits, query.resources.phrases};
    if (!engaged(context, query.composition)) return false;
    const std::string_view code = code_of(query.composition);
    if ((!code.empty() || lists_bare()) && code.size() <= kMaxCode) find(query, code, out);
    return true;
}

std::optional<std::string> LocalMode::spells_english(const Query &query) const {
    const ModeContext context{query.options, query.traits, query.resources.phrases};
    if (!english() || !engaged(context, query.composition)) return std::nullopt;
    return query.composition.literal().substr(1);
}

bool LocalMode::takes(const ModeContext &, std::string_view, char ch) const {
    return is_ascii_letter(ch);
}

std::optional<size_t> LocalMode::choose(std::string_view, const std::vector<Candidate> &candidates, char ch) const {
    if (ch < '1' || ch > '9' || static_cast<size_t>(ch - '1') >= candidates.size()) return std::nullopt;
    return static_cast<size_t>(ch - '1');
}

std::vector<std::string> LocalMode::full_pinyin(const Query &query, std::string_view code) {
    std::vector<std::string> out;
    if (!query.traits.shuangpin_codes) return out;
    const ShuangpinDecode decoded = decode(query, code);
    if (!decoded.partial_key.empty()) return out;
    for (const auto &reading : decoded.readings) out.push_back(join(reading, ""));
    return out;
}

std::vector<std::string> LocalMode::open_pinyin(const Query &query, std::string_view code) {
    std::vector<std::string> out;
    if (!query.traits.shuangpin_codes) return out;
    const ShuangpinDecode decoded = decode(query, code);
    if (decoded.partial_key.empty()) return out;
    std::string initial = decoded.partial_key;
    for (const auto &[name, key] : shuangpin_profile(query.options.shuangpin).initials) {
        if (key == decoded.partial_key && name.size() > 1) initial = name;
    }
    if (decoded.readings.empty()) return {initial};
    for (const auto &reading : decoded.readings) out.push_back(join(reading, "") + initial);
    return out;
}

LocalMode::Spellings LocalMode::spellings_of(const Query &query, std::string_view code) {
    const std::string typed(code);
    if (!query.traits.shuangpin_codes) return {{typed}, {typed}};
    Spellings out{{typed}, full_pinyin(query, code)};
    for (const auto &pinyin : out.preferred) out.all.push_back(pinyin);
    for (auto &pinyin : open_pinyin(query, code)) out.all.push_back(std::move(pinyin));
    return out;
}

bool LocalMode::is_shuangpin_final_key(const ModeContext &context, char ch) {
    if (!context.traits.shuangpin_codes || is_ascii_letter(ch)) return false;
    for (const auto &[final_, key] : shuangpin_profile(context.options.shuangpin).finals) {
        if (key == std::string(1, ch)) return true;
    }
    return false;
}

Candidate *LocalMode::offer(const Query &query, std::vector<Candidate> &out, std::string text, Source source,
                            std::string annotation) {
    if (traits_of(source).glyphs == Glyphs::Checked && !query.resources.displayable(text)) return nullptr;
    const int length = static_cast<int>(query.composition.keys.size());
    const double score = 100.0 - static_cast<double>(out.size()) * 0.001;
    Candidate row;
    row.text = std::move(text);
    row.key = query.composition.keys;
    row.source = source;
    row.annotation = std::move(annotation);
    row.score = score;
    row.consumed_raw = length;
    out.push_back(std::move(row));
    return &out.back();
}

} // namespace msime
