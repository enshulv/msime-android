#include "msime/syllables.h"
#include "schemes/scheme.h"

#include <algorithm>

namespace msime {

namespace {

constexpr size_t kLongestSyllable = 6;

bool cuts_into_prefixes(const std::string &part) {
    std::vector<bool> reached(part.size() + 1, false);
    reached[0] = true;
    for (size_t start = 0; start < part.size(); ++start) {
        if (!reached[start]) continue;
        for (size_t length = 1; length <= kLongestSyllable && start + length <= part.size(); ++length) {
            const std::string piece = part.substr(start, length);
            if (is_complete_syllable(piece) || is_pinyin_prefix(piece)) reached[start + length] = true;
        }
    }
    return reached.back();
}

class QuanpinScheme : public Scheme {
  public:
    KeyAction letter(const CompositionView &composition, const SessionOptions &, char ch) const override {
        const bool boundary = ch == '\'' && !composition.keys.empty();
        return is_ascii_letter(ch) || boundary ? KeyAction::Accept : KeyAction::Reject;
    }

    std::string preedit(const CompositionView &composition, const HelpcodeSplit &helpcode) const override {
        const std::string base = helpcode.active() ? helpcode.readings.front().pinyin : composition.keys;
        auto segments = enumerate_segmentations(base, 1);
        std::string shown = !segments.empty() ? join_key(segments.front(), ' ') : loosely(base);
        if (helpcode.active()) shown += " " + helpcode.readings.front().marks.back().text;
        return shown;
    }

    static std::string loosely(const std::string &base) {
        const auto cuts = loose_segmentations(base);
        if (base.find('\'') != std::string::npos || cuts.empty()) return base;
        Segments pieces;
        for (const auto &piece : cuts.front()) pieces.push_back(piece.text);
        return join_key(pieces, ' ');
    }

    bool completes(const std::string &pinyin, const SessionOptions &) const override {
        return is_complete_pinyin_input(pinyin);
    }

    bool readable(const std::string &pinyin, const SessionOptions &) const override {
        for (const auto &part : split(pinyin, '\'')) {
            if (!cuts_into_prefixes(part)) return false;
        }
        return true;
    }

    std::vector<std::string> codes_of(const std::string &syllable, const SessionOptions &) const override {
        return {syllable};
    }

    std::string full_spelling(const std::string &pinyin, const SessionOptions &) const override { return pinyin; }

    std::vector<Syllable> syllables(const std::string &pinyin, const SessionOptions &) const override {
        std::vector<Syllable> out;
        for (const auto &part : split(pinyin, '\'')) {
            if (part.empty()) continue;
            std::string tail;
            for (const auto &syllable : split_partial_input(part, &tail)) {
                out.push_back({syllable, is_complete_syllable(syllable)});
            }
            if (!tail.empty()) out.push_back({tail, false});
        }
        return out;
    }

    HelpcodeSplit helpcode(const Query &query) const override {
        const HelpcodeTable *table = helpcode_table(query);
        if (!query.options.helpcode_enabled || !query.options.quanpin_helpcode || !table || !table->loaded()) return {};
        const std::string &keys = query.composition.keys;
        const std::string &typed = query.composition.literal();
        for (size_t length = 2; length > 0; --length) {
            if (keys.size() <= length) continue;
            const size_t at = keys.size() - length;
            const bool upper =
                std::all_of(typed.begin() + at, typed.end(), [](char ch) { return ch >= 'A' && ch <= 'Z'; });
            if (!upper || !completes(keys.substr(0, at), query.options)) continue;
            HelpcodeSplit split;
            split.code = keys.substr(at);
            split.takes_last_key = true;
            split.shown = typed;
            HelpcodeReading reading;
            reading.pinyin = keys.substr(0, at);
            for (size_t i = 0; i < at; ++i) reading.ends.push_back(static_cast<int>(i + 1));
            reading.marks.push_back({at, typed.substr(at), true});
            split.readings.push_back(std::move(reading));
            return split;
        }
        return {};
    }

    Reading read(const Query &, const std::string &pinyin) const override {
        Reading reading;
        reading.kind = Reading::Kind::Pinyin;
        reading.input = pinyin;
        return reading;
    }
};

} // namespace

std::unique_ptr<Scheme> make_quanpin_scheme() {
    return std::make_unique<QuanpinScheme>();
}

} // namespace msime
