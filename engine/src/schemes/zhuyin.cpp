#include "msime/schemes/zhuyin.h"

#include "msime/utf8.h"
#include "schemes/scheme.h"

#include <array>

namespace msime {

namespace {

constexpr int kSyllableLimit = 20;
constexpr int kSlots = 3;

struct DachenKey {
    char key;
    const char *symbol;
    int kind; // 0 initial, 1 medial, 2 rime
};

const DachenKey kDachen[] = {
    {'1', "ㄅ", 0}, {'q', "ㄆ", 0}, {'a', "ㄇ", 0}, {'z', "ㄈ", 0}, {'2', "ㄉ", 0}, {'w', "ㄊ", 0}, {'s', "ㄋ", 0},
    {'x', "ㄌ", 0}, {'e', "ㄍ", 0}, {'d', "ㄎ", 0}, {'c', "ㄏ", 0}, {'r', "ㄐ", 0}, {'f', "ㄑ", 0}, {'v', "ㄒ", 0},
    {'5', "ㄓ", 0}, {'t', "ㄔ", 0}, {'g', "ㄕ", 0}, {'b', "ㄖ", 0}, {'y', "ㄗ", 0}, {'h', "ㄘ", 0}, {'n', "ㄙ", 0},
    {'u', "ㄧ", 1}, {'j', "ㄨ", 1}, {'m', "ㄩ", 1}, {'8', "ㄚ", 2}, {'i', "ㄛ", 2}, {'k', "ㄜ", 2}, {',', "ㄝ", 2},
    {'9', "ㄞ", 2}, {'o', "ㄟ", 2}, {'l', "ㄠ", 2}, {'.', "ㄡ", 2}, {'0', "ㄢ", 2}, {'p', "ㄣ", 2}, {';', "ㄤ", 2},
    {'/', "ㄥ", 2}, {'-', "ㄦ", 2},
};

struct Mark {
    char key;
    const char *text;
};

const Mark kMarks[] = {{'<', "，"}, {'>', "。"}, {'?', "？"}, {':', "："},
                       {'[', "「"}, {']', "」"}, {'{', "『"}, {'}', "』"}};

char lowered(char key) {
    return key >= 'A' && key <= 'Z' ? static_cast<char>(key - 'A' + 'a') : key;
}

const DachenKey *find_key(char key) {
    for (const auto &entry : kDachen) {
        if (entry.key == key) return &entry;
    }
    return nullptr;
}

const char *tone_mark(char key) {
    switch (key) {
    case '6': return "ˊ";
    case '3': return "ˇ";
    case '4': return "ˋ";
    case '7': return "˙";
    default: return "";
    }
}

class OpenSyllable {
  public:
    void fill(const DachenKey &entry) { slots_[static_cast<size_t>(entry.kind)] = &entry; }
    bool empty() const { return !slots_[0] && !slots_[1] && !slots_[2]; }
    void clear() { slots_ = {}; }
    void erase_last() {
        for (size_t kind = kSlots; kind-- > 0;) {
            if (!slots_[kind]) continue;
            slots_[kind] = nullptr;
            return;
        }
    }
    std::string symbols() const {
        std::string out;
        for (const auto *entry : slots_) {
            if (entry) out += entry->symbol;
        }
        return out;
    }
    std::string keys() const {
        std::string out;
        for (const auto *entry : slots_) {
            if (entry) out.push_back(entry->key);
        }
        return out;
    }

  private:
    std::array<const DachenKey *, kSlots> slots_{};
};

struct Editing {
    ZhuyinParse parse;
    std::string done;
    OpenSyllable open;
};

Editing edit(const std::string &keys) {
    Editing out;
    out.parse = parse_dachen(keys);
    out.done = keys.substr(0, keys.size() - static_cast<size_t>(out.parse.open_raw_len));
    for (char key : keys.substr(out.done.size())) {
        if (const DachenKey *entry = find_key(lowered(key))) out.open.fill(*entry);
    }
    return out;
}

bool known_syllable(const Resources &resources, const std::string &reading) {
    if (!resources.zhuyin || !resources.zhuyin->loaded()) return true;
    if (!resources.zhuyin->lookup(reading).empty()) return true;
    return resources.user && !resources.user->lookup(reading).empty();
}

bool is_symbol_stroke(const KeyStroke &stroke) {
    if (stroke.kind != KeyKind::Char || stroke.ch != lowered(stroke.ch)) return false;
    if (stroke.shift && is_ascii_letter(stroke.ch)) return false;
    return find_key(stroke.ch) != nullptr;
}

const char *mark_of(const KeyStroke &stroke) {
    if (stroke.kind != KeyKind::Char) return nullptr;
    for (const auto &mark : kMarks) {
        if (mark.key == stroke.ch) return mark.text;
    }
    return nullptr;
}

KeyPlan outcome_of(KeyOutcome outcome) {
    KeyPlan plan;
    plan.outcome = outcome;
    return plan;
}

KeyPlan typing(char key, KeyOutcome outcome = KeyOutcome::Handled) {
    KeyPlan plan = outcome_of(outcome);
    plan.type = key;
    return plan;
}

KeyPlan committing(KeyOutcome outcome, const char *text = "") {
    KeyPlan plan = outcome_of(outcome);
    plan.commit = true;
    plan.text = text;
    return plan;
}

KeyPlan commit_and_pass(const KeyStroke &stroke) {
    const bool types_something =
        stroke.kind == KeyKind::Char || stroke.kind == KeyKind::Numpad || stroke.kind == KeyKind::Tab;
    return types_something ? committing(KeyOutcome::Pass) : KeyPlan{};
}

KeyPlan plan_with_list(const KeyStroke &stroke) {
    const bool numbered = stroke.kind == KeyKind::Char || stroke.kind == KeyKind::Numpad;
    if (numbered && stroke.ch >= '1' && stroke.ch <= '9') {
        KeyPlan plan = outcome_of(KeyOutcome::SelectOnPage);
        plan.ordinal = stroke.ch - '0';
        return plan;
    }
    if (is_symbol_stroke(stroke)) return typing(stroke.ch, KeyOutcome::CloseList);
    switch (stroke.kind) {
    case KeyKind::Space: return outcome_of(KeyOutcome::SelectHighlighted);
    case KeyKind::Up: return outcome_of(KeyOutcome::HighlightPrevious);
    case KeyKind::Down: return outcome_of(KeyOutcome::HighlightNext);
    case KeyKind::PageUp: return outcome_of(KeyOutcome::PreviousPage);
    case KeyKind::PageDown: return outcome_of(KeyOutcome::NextPage);
    case KeyKind::Tab: return outcome_of(stroke.shift ? KeyOutcome::PreviousPage : KeyOutcome::NextPage);
    case KeyKind::Enter: return committing(KeyOutcome::Handled);
    case KeyKind::Backspace:
    case KeyKind::Escape: return outcome_of(KeyOutcome::CloseList);
    case KeyKind::Left:
    case KeyKind::Right:
    case KeyKind::Home:
    case KeyKind::End:
    case KeyKind::Delete:
    case KeyKind::Insert: return outcome_of(KeyOutcome::Handled);
    default: return commit_and_pass(stroke);
    }
}

KeyPlan plan_without_list(const KeyStroke &stroke, const ZhuyinKeyState &state) {
    if (is_symbol_stroke(stroke)) return typing(stroke.ch);
    if (stroke.kind == KeyKind::Char && dachen_is_tone_key(stroke.ch) && state.open) return typing(stroke.ch);
    switch (stroke.kind) {
    case KeyKind::Space:
        if (state.open) return typing(' ');
        return outcome_of(state.has_list ? KeyOutcome::OpenList : KeyOutcome::Handled);
    case KeyKind::Down: return outcome_of(state.completed ? KeyOutcome::OpenList : KeyOutcome::Handled);
    case KeyKind::Enter: return committing(KeyOutcome::Handled);
    case KeyKind::Backspace: {
        KeyPlan plan = outcome_of(KeyOutcome::Handled);
        plan.erase = true;
        return plan;
    }
    case KeyKind::Escape: {
        KeyPlan plan = outcome_of(KeyOutcome::Handled);
        plan.clear = true;
        return plan;
    }
    case KeyKind::Up:
    case KeyKind::Left:
    case KeyKind::Right:
    case KeyKind::Home:
    case KeyKind::End:
    case KeyKind::Delete:
    case KeyKind::Insert:
    case KeyKind::PageUp:
    case KeyKind::PageDown: return outcome_of(KeyOutcome::Handled);
    default: return commit_and_pass(stroke);
    }
}

class ZhuyinScheme : public Scheme {
  public:
    SchemeTraits traits() const override { return {false, false, false, true, false, false, false, false, false}; }

    bool exclusive(const SessionOptions &options) const override { return options.mode == InputMode::Chinese; }

    KeyAction letter(const CompositionView &composition, const SessionOptions &options, char ch) const override {
        if (!exclusive(options)) return is_ascii_letter(ch) ? KeyAction::Accept : KeyAction::Reject;
        if (dachen_is_tone_key(ch)) return ch == ' ' ? KeyAction::Reject : tone(composition);
        return find_key(lowered(ch)) ? KeyAction::Accept : KeyAction::Reject;
    }

    KeyAction digit(const CompositionView &composition, char ch) const override {
        return dachen_is_tone_key(ch) ? tone(composition) : KeyAction::Accept;
    }

    std::optional<Rewrite> retype(const CompositionView &composition, const SessionOptions &options,
                                  const Resources &resources, char key) const override {
        if (!exclusive(options)) return std::nullopt;
        key = lowered(key);
        Editing now = edit(composition.keys);
        const size_t syllables = now.parse.syllables.size();
        if (dachen_is_tone_key(key)) {
            if (now.open.empty() || !known_syllable(resources, now.open.symbols() + tone_mark(key))) {
                return Rewrite{composition.keys, syllables};
            }
            return Rewrite{now.done + now.open.keys() + key, syllables + 1};
        }
        const DachenKey *entry = find_key(key);
        if (!entry) return std::nullopt;
        now.open.fill(*entry);
        return Rewrite{now.done + now.open.keys(), syllables};
    }

    std::optional<Rewrite> erase(const CompositionView &composition, const SessionOptions &options) const override {
        if (!exclusive(options) || composition.keys.empty()) return std::nullopt;
        Editing now = edit(composition.keys);
        const size_t syllables = now.parse.syllables.size();
        if (!now.open.empty()) {
            now.open.erase_last();
            return Rewrite{now.done + now.open.keys(), syllables};
        }
        if (syllables == 0) return Rewrite{{}, 0};
        const auto last = static_cast<size_t>(now.parse.syllables.back().raw_len);
        return Rewrite{now.done.substr(0, now.done.size() - last), syllables - 1};
    }

    std::string preedit(const CompositionView &composition, const HelpcodeSplit &) const override {
        return parse_dachen(composition.keys).open;
    }

    Reading read(const Query &query, const std::string &) const override {
        Reading reading;
        reading.kind = Reading::Kind::Zhuyin;
        reading.input = query.composition.keys;
        reading.zhuyin = parse_dachen(query.composition.keys);
        reading.fixed = query.composition.fixed;
        return reading;
    }

    SpaceAction space(const CompositionView &composition, const std::vector<Candidate> &candidates) const override {
        if (composition.keys.empty()) return SpaceAction::Idle;
        if (!parse_dachen(composition.keys).open.empty()) return SpaceAction::Append;
        return candidates.empty() ? SpaceAction::CommitRaw : SpaceAction::SelectFirst;
    }

    std::optional<FixedSpan> revision(const CompositionView &composition, const Candidate &candidate) const override {
        if (candidate.source == source::kConversion) return std::nullopt;
        const int total = static_cast<int>(parse_dachen(composition.keys).syllables.size());
        int length = 1;
        for (char ch : candidate.key) length += ch == ' ' ? 1 : 0;
        if (length > total) return std::nullopt;
        return FixedSpan{total - length, length, candidate.text};
    }

    const Segment *overflow(const std::vector<Segment> &segments) const override {
        int syllables = 0;
        for (const auto &segment : segments) syllables += segment.syllables;
        return syllables > kSyllableLimit ? &segments.front() : nullptr;
    }

  private:
    static KeyAction tone(const CompositionView &composition) {
        return composition.keys.empty() ? KeyAction::Reject : KeyAction::Accept;
    }
};

} // namespace

std::string dachen_symbol(char key) {
    const DachenKey *entry = find_key(lowered(key));
    return entry ? entry->symbol : std::string();
}

bool dachen_is_tone_key(char key) {
    return key == ' ' || key == '6' || key == '3' || key == '4' || key == '7';
}

ZhuyinParse parse_dachen(const std::string &keys) {
    ZhuyinParse out;
    OpenSyllable open;
    int pending = 0;
    for (char raw_key : keys) {
        const char key = lowered(raw_key);
        ++pending;
        if (dachen_is_tone_key(key)) {
            if (open.empty()) continue;
            out.syllables.push_back(ZhuyinSyllable{open.symbols() + tone_mark(key), pending, true});
            open.clear();
            pending = 0;
        } else if (const DachenKey *entry = find_key(key)) {
            open.fill(*entry);
        }
    }
    out.open = open.symbols();
    out.open_raw_len = pending;
    return out;
}

KeyPlan plan_zhuyin_key(const KeyStroke &stroke, const ZhuyinKeyState &state) {
    if (stroke.ctrl || stroke.alt) return {};
    const char *mark = mark_of(stroke);
    if (!state.composing) {
        if (mark) {
            KeyPlan plan = outcome_of(KeyOutcome::Handled);
            plan.text = mark;
            return plan;
        }
        return is_symbol_stroke(stroke) && !stroke.caps_lock ? typing(stroke.ch) : KeyPlan{};
    }
    if (mark) return committing(KeyOutcome::Handled, mark);
    return state.list_open ? plan_with_list(stroke) : plan_without_list(stroke, state);
}

std::unique_ptr<Scheme> make_zhuyin_scheme() {
    return std::make_unique<ZhuyinScheme>();
}

} // namespace msime
