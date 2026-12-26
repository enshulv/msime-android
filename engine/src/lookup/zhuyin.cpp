#include "msime/lookup/zhuyin.h"

#include <algorithm>

namespace msime {

namespace {

constexpr size_t kRevisionsPerStart = 256;

struct Split {
    int64_t squares = 0;
    int64_t weight = 0;
    size_t end = 0;
    std::string text;
};

std::string reading_of(const std::vector<std::string> &syllables, size_t from, size_t to) {
    std::string out;
    for (size_t i = from; i < to; ++i) {
        if (i != from) out.push_back(' ');
        out += syllables[i];
    }
    return out;
}

bool heavier(const ZhuyinWord &a, const ZhuyinWord &b) {
    return a.weight != b.weight ? a.weight > b.weight : a.text < b.text;
}

std::vector<ZhuyinWord> merged_words(const std::string &reading, const Dictionary *dict, const UserDictionary &user) {
    std::vector<ZhuyinWord> words;
    if (!dict || !dict->loaded()) return words;
    for (const auto *item : dict->lookup(reading)) words.push_back({item->value, item->total_weight(), false});
    const auto &learned = user.lookup(reading);
    if (learned.empty()) return words;
    const int64_t top = words.empty() ? 0 : words.front().weight;
    for (const auto *entry : learned) {
        const auto found =
            std::find_if(words.begin(), words.end(), [&](const ZhuyinWord &word) { return word.text == entry->value; });
        const ZhuyinWord word{entry->value, top + entry->weight, true};
        if (found == words.end())
            words.push_back(word);
        else
            *found = word;
    }
    std::sort(words.begin(), words.end(), heavier);
    return words;
}

} // namespace

std::vector<Segment> convert_zhuyin(const std::vector<std::string> &syllables, const std::vector<FixedSpan> &fixed,
                                    const ZhuyinWords &words) {
    const size_t count = syllables.size();
    std::vector<const FixedSpan *> starts(count, nullptr);
    std::vector<size_t> limit(count, count);
    for (const auto &span : fixed) {
        const auto start = static_cast<size_t>(span.start);
        if (span.start < 0 || span.length < 1 || start + static_cast<size_t>(span.length) > count) continue;
        starts[start] = &span;
        for (size_t i = 0; i < start; ++i) limit[i] = std::min(limit[i], start);
    }

    std::vector<Split> best(count + 1);
    for (size_t i = count; i-- > 0;) {
        bool chosen = false;
        const auto consider = [&](size_t end, int64_t weight, const std::string &text) {
            const auto length = static_cast<int64_t>(end - i);
            const int64_t squares = length * length + best[end].squares;
            const int64_t total = weight + best[end].weight;
            if (chosen && (squares < best[i].squares || (squares == best[i].squares && total <= best[i].weight)))
                return;
            best[i] = Split{squares, total, end, text};
            chosen = true;
        };
        if (const FixedSpan *span = starts[i]) {
            consider(i + static_cast<size_t>(span->length), 0, span->text);
            continue;
        }
        for (size_t end = limit[i]; end > i; --end) {
            const std::vector<ZhuyinWord> found = words(reading_of(syllables, i, end));
            if (!found.empty())
                consider(end, found.front().weight, found.front().text);
            else if (end == i + 1)
                consider(end, 0, syllables[i]);
        }
    }

    std::vector<Segment> segments;
    for (size_t i = 0; i < count; i = best[i].end) {
        segments.push_back(Segment{best[i].text, static_cast<int>(best[i].end - i), 0});
    }
    return segments;
}

Conversion decode_zhuyin(const std::string &keys, const ZhuyinParse &parse, const std::vector<FixedSpan> &fixed,
                         const Dictionary *dict, const UserDictionary &user) {
    Conversion out;
    std::vector<std::string> syllables;
    for (const auto &syllable : parse.syllables) syllables.push_back(syllable.text);
    if (syllables.empty()) return out;

    const ZhuyinWords words = [&](const std::string &reading) { return merged_words(reading, dict, user); };
    out.segments = convert_zhuyin(syllables, fixed, words);
    size_t at = 0;
    for (auto &segment : out.segments) {
        for (int i = 0; i < segment.syllables; ++i) segment.raw += parse.syllables[at++].raw_len;
    }
    if (!dict || !dict->loaded()) return out;

    const int length = static_cast<int>(keys.size());
    out.candidates.push_back(Candidate{joined(out.segments), reading_of(syllables, 0, syllables.size()),
                                       source::kConversion, "", 0.0, length, true, 0, false});
    for (size_t start = 0; start < syllables.size(); ++start) {
        const std::string reading = reading_of(syllables, start, syllables.size());
        std::vector<ZhuyinWord> found = words(reading);
        if (found.size() > kRevisionsPerStart) found.resize(kRevisionsPerStart);
        for (const auto &word : found) {
            out.candidates.push_back(Candidate{word.text, reading, word.user ? source::kUser : source::kQuanpin, "",
                                               0.0, length, start == 0, static_cast<int32_t>(word.weight), word.user});
        }
    }
    return out;
}

} // namespace msime
