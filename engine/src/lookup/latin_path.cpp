#include "msime/lookup/latin_path.h"

#include "msime/syllables.h"
#include "msime/utf8.h"

#include <limits>
#include <utility>

namespace msime {

namespace {

struct Code {
    std::string typed;
    std::string syllable;
};

struct Step {
    size_t units = std::numeric_limits<size_t>::max();
    size_t length = 0;
    std::string syllable;
    const LatinWord *word = nullptr;
};

bool starts_at(std::string_view typed, size_t at, const std::string &code) {
    return !code.empty() && typed.compare(at, code.size(), code) == 0;
}

size_t word_length(std::string_view typed, size_t at, const LatinWord &word, const TypedCodes &codes_of) {
    const std::u32string chars = utf8_to_utf32(word.text);
    if (word.whole_only || chars.size() != word.units.size()) return 0;
    size_t end = at;
    for (size_t i = 0; i < chars.size(); ++i) {
        const std::string &unit = word.units[i];
        size_t length = 0;
        if (chars[i] < 128) {
            if (starts_at(typed, end, unit)) length = unit.size();
        } else {
            for (const auto &code : codes_of(unit)) {
                if (starts_at(typed, end, code)) length = code.size();
            }
        }
        if (length == 0) return 0;
        end += length;
    }
    return end - at;
}

std::vector<Code> syllable_codes(const TypedCodes &codes_of) {
    std::vector<Code> out;
    for (const auto &syllable : intact_syllable_set()) {
        for (auto &code : codes_of(syllable)) out.push_back({std::move(code), syllable});
    }
    return out;
}

void take(Step &best, const std::vector<Step> &steps, size_t next, size_t units, Step candidate) {
    if (steps[next].units == std::numeric_limits<size_t>::max()) return;
    candidate.units = steps[next].units + units;
    if (candidate.units < best.units || (candidate.units == best.units && candidate.length > best.length))
        best = std::move(candidate);
}

} // namespace

std::optional<LatinPath> latin_path(std::string_view typed, const std::vector<LatinWord> &words,
                                    const TypedCodes &codes_of) {
    if (typed.empty() || words.empty()) return std::nullopt;
    const std::vector<Code> syllables = syllable_codes(codes_of);
    const size_t n = typed.size();
    std::vector<bool> pinyin(n + 1, false);
    std::vector<Step> steps(n + 1);
    pinyin[n] = true;
    steps[n].units = 0;
    for (size_t at = n; at-- > 0;) {
        if (typed[at] == '\'') {
            pinyin[at] = pinyin[at + 1];
            take(steps[at], steps, at + 1, 0, {0, 1, "", nullptr});
            continue;
        }
        for (const auto &code : syllables) {
            if (!starts_at(typed, at, code.typed)) continue;
            const size_t next = at + code.typed.size();
            if (pinyin[next]) pinyin[at] = true;
            take(steps[at], steps, next, 1, {0, code.typed.size(), code.syllable, nullptr});
        }
        for (const auto &word : words) {
            const size_t length = word_length(typed, at, word, codes_of);
            if (length != 0) take(steps[at], steps, at + length, word.units.size(), {0, length, "", &word});
        }
    }
    if (pinyin[0] || steps[0].units == std::numeric_limits<size_t>::max()) return std::nullopt;

    LatinPath path;
    for (size_t at = 0; at < n; at += steps[at].length) {
        const Step &step = steps[at];
        if (step.word) {
            const size_t start = path.syllables.size();
            for (const auto &word : words) {
                if (word.units == step.word->units && word_length(typed, at, word, codes_of) == step.length)
                    path.words.push_back({start, word.units.size(), word.text, word.weight});
            }
            path.syllables.insert(path.syllables.end(), step.word->units.begin(), step.word->units.end());
        } else if (!step.syllable.empty()) {
            path.syllables.push_back(step.syllable);
        }
    }
    return path;
}

} // namespace msime
