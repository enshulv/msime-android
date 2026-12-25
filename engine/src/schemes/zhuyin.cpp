#include "msime/schemes/zhuyin.h"

#include "msime/utf8.h"
#include "schemes/scheme.h"

namespace msime {

namespace {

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

const DachenKey *find_key(char key) {
    for (const auto &entry : kDachen) {
        if (entry.key == key) return &entry;
    }
    return nullptr;
}

bool is_initial_symbol(const std::string &symbol) {
    for (const auto &entry : kDachen) {
        if (entry.kind == 0 && symbol == entry.symbol) return true;
    }
    return false;
}

std::string first_char(const std::string &text) {
    if (text.empty()) return {};
    size_t pos = 0;
    utf8_next(text, pos);
    return text.substr(0, pos);
}

class ZhuyinScheme : public Scheme {
  public:
    SchemeTraits traits() const override { return {false, false, false, true, false, false, false, false, false}; }

    KeyAction letter(const CompositionView &, const SessionOptions &options, char ch) const override {
        const bool symbol = is_ascii_digit(ch) || std::string(",./;-").find(ch) != std::string::npos;
        const bool accepted = is_ascii_letter(ch) || (options.mode == InputMode::Chinese && symbol);
        return accepted ? KeyAction::Accept : KeyAction::Reject;
    }

    KeyAction digit(const CompositionView &, char) const override { return KeyAction::Accept; }

    std::string preedit(const CompositionView &composition, const HelpcodeSplit &) const override {
        return parse_dachen(composition.keys).display();
    }

    Reading read(const Query &query, const std::string &) const override {
        Reading reading;
        reading.kind = Reading::Kind::Zhuyin;
        reading.input = query.composition.keys;
        reading.zhuyin = parse_dachen(query.composition.keys);
        return reading;
    }

    SpaceAction space(const CompositionView &composition, const std::vector<Candidate> &candidates) const override {
        const std::string &raw = composition.keys;
        if (raw.empty()) return SpaceAction::Idle;
        if (!dachen_is_tone_key(raw.back())) return SpaceAction::Append;
        return candidates.empty() ? SpaceAction::CommitRaw : SpaceAction::SelectFirst;
    }
};

} // namespace

std::string dachen_symbol(char key) {
    if (key >= 'A' && key <= 'Z') key = static_cast<char>(key - 'A' + 'a');
    const DachenKey *entry = find_key(key);
    return entry ? entry->symbol : std::string();
}

bool dachen_is_tone_key(char key) {
    return key == ' ' || key == '6' || key == '3' || key == '4' || key == '7';
}

ZhuyinParse parse_dachen(const std::string &keys) {
    ZhuyinParse out;
    std::string open;
    int open_raw = 0;
    for (char raw_key : keys) {
        char key = raw_key;
        if (key >= 'A' && key <= 'Z') key = static_cast<char>(key - 'A' + 'a');
        if (dachen_is_tone_key(key)) {
            if (!open.empty()) {
                std::string tone;
                if (key == '6')
                    tone = "ˊ";
                else if (key == '3')
                    tone = "ˇ";
                else if (key == '4')
                    tone = "ˋ";
                else if (key == '7')
                    tone = "˙";
                out.syllables.push_back(ZhuyinSyllable{open + tone, open_raw + 1, true});
                open.clear();
                open_raw = 0;
            }
            continue;
        }
        const DachenKey *entry = find_key(key);
        if (!entry) continue;
        std::string symbol = entry->symbol;
        if (entry->kind == 0 && !open.empty() && is_initial_symbol(first_char(open))) {
            // A new initial starts a new syllable.
            out.syllables.push_back(ZhuyinSyllable{open, open_raw, false});
            open = symbol;
            open_raw = 1;
        } else {
            open += symbol;
            ++open_raw;
        }
    }
    out.open = open;
    out.open_raw_len = open_raw;
    return out;
}

std::unique_ptr<Scheme> make_zhuyin_scheme() {
    return std::make_unique<ZhuyinScheme>();
}

} // namespace msime
