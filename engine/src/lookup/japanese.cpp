#include "lookup/japanese.h"

#include "msime/utf8.h"

#include <algorithm>
#include <unordered_set>

namespace msime {

namespace {

constexpr size_t kBeam = 12;
constexpr size_t kLongestWord = 24;
constexpr size_t kWordsPerReading = 48;
constexpr int kUnknownCost = 100000;
constexpr int kAlternativeMargin = 1800;
constexpr size_t kAlternativeLimit = 3;
constexpr size_t kExactLimit = 16;
constexpr size_t kLongerLimit = 16;
constexpr size_t kPredictionLimit = 32;
constexpr size_t kPrefixLimit = 16;
constexpr size_t kCompletionLimit = 2;
constexpr size_t kMissingLimit = 2;
constexpr int kMissingCost = 600;
constexpr int kBeyondCost = 160;
constexpr const char *kLongMark = "ー";

struct State {
    int cost = 0;
    uint16_t right = 0;
    size_t from = 0;
    size_t previous = 0;
    std::string_view piece;
    bool known = true;
    bool lone_mark = false;
    std::string text;
};

struct Ranked {
    int cost;
    std::string text;
    std::string reading;
};

std::vector<JapaneseWord> cheapest(std::vector<Ranked> found, size_t limit, int consumed) {
    std::stable_sort(found.begin(), found.end(), [](const Ranked &a, const Ranked &b) { return a.cost < b.cost; });
    std::vector<JapaneseWord> out;
    std::unordered_set<std::string> seen;
    for (auto &item : found) {
        if (out.size() == limit) break;
        if (!seen.insert(item.text).second) continue;
        out.push_back({std::move(item.text), std::move(item.reading), consumed});
    }
    return out;
}

class Lattice {
  public:
    Lattice(const JapaneseDictionary &dictionary, const std::vector<std::string> &characters)
        : dictionary_(dictionary), characters_(characters), states_(characters.size() + 1) {
        states_.front().push_back({});
        for (size_t start = 0; start < characters_.size(); ++start) {
            settle(start);
            extend(start);
        }
        settle(characters_.size());
    }

    const std::vector<State> &at(size_t position) const { return states_[position]; }

    std::vector<State> complete() const {
        std::vector<State> out = states_.back();
        for (auto &state : out) state.cost += dictionary_.connection(state.right, 0);
        std::stable_sort(out.begin(), out.end(), [](const State &a, const State &b) { return a.cost < b.cost; });
        return out;
    }

  private:
    void settle(size_t position) {
        if (position == 0) return;
        std::vector<State> &states = states_[position];
        std::stable_sort(states.begin(), states.end(), [](const State &a, const State &b) { return a.cost < b.cost; });
        std::vector<State> kept;
        std::unordered_set<std::string> seen;
        for (auto &state : states) {
            if (kept.size() == kBeam) break;
            const State &before = states_[state.from][state.previous];
            state.text = before.text + std::string(state.piece);
            if (!seen.insert(state.text + '\t' + std::to_string(state.right)).second) continue;
            state.lone_mark = before.lone_mark || state.lone_mark;
            state.known = before.known && state.known;
            kept.push_back(std::move(state));
        }
        states = std::move(kept);
    }

    void extend(size_t start) {
        std::string span;
        for (size_t end = start; end < characters_.size() && end - start < kLongestWord; ++end) {
            span += characters_[end];
            const JapaneseReadings range = dictionary_.starting_with(span);
            if (range.first == range.last) break;
            if (dictionary_.reading(range.first) != span) continue;
            const size_t count = std::min(dictionary_.entry_count_of(range.first), kWordsPerReading);
            for (size_t nth = 0; nth < count; ++nth) {
                const JapaneseEntry word = dictionary_.entry(range.first, nth);
                offer(start, end + 1, word.cost, word.left, word.right, word.surface, true, span == kLongMark);
            }
        }
        if (start < characters_.size()) {
            offer(start, start + 1, kUnknownCost, 0, 0, characters_[start], false, characters_[start] == kLongMark);
        }
    }

    void offer(size_t from, size_t to, int cost, uint16_t left, uint16_t right, std::string_view piece, bool known,
               bool lone_mark) {
        const std::vector<State> &before = states_[from];
        for (size_t i = 0; i < before.size(); ++i) {
            const int total = before[i].cost + dictionary_.connection(before[i].right, left) + cost;
            states_[to].push_back({total, right, from, i, piece, known, lone_mark, {}});
        }
    }

    const JapaneseDictionary &dictionary_;
    const std::vector<std::string> &characters_;
    std::vector<std::vector<State>> states_;
};

class Matcher {
  public:
    Matcher(const JapaneseDictionary &dictionary, const JapaneseReading &reading)
        : dictionary_(dictionary), reading_(reading) {
        for (size_t i = 0; i < reading_.kana.size(); ++i) {
            for (char32_t cp : utf8_to_utf32(reading_.kana[i])) {
                characters_.push_back(utf32_to_utf8(std::u32string(1, cp)));
            }
            text_ += reading_.kana[i];
            breaks_.push_back(characters_.size());
        }
    }

    JapaneseMatches run() {
        JapaneseMatches out;
        if (reading_.expansions.empty()) {
            whole(out);
        } else {
            predict(out);
        }
        return out;
    }

  private:
    int formed() const { return reading_.ends.empty() ? 0 : reading_.ends.back(); }

    int edges(const JapaneseEntry &word) const {
        return word.cost + dictionary_.connection(0, word.left) + dictionary_.connection(word.right, 0);
    }

    bool is_word(const std::string &reading) const {
        size_t index = 0;
        return dictionary_.find(reading, index);
    }

    std::vector<JapaneseWord> words_reading(const std::string &reading, size_t limit, int consumed) const {
        std::vector<JapaneseWord> out;
        size_t index = 0;
        if (!dictionary_.find(reading, index)) return out;
        const size_t count = std::min(dictionary_.entry_count_of(index), limit);
        for (size_t nth = 0; nth < count; ++nth) {
            out.push_back({std::string(dictionary_.entry(index, nth).surface), reading, consumed});
        }
        return out;
    }

    template <typename Visit> void each_starting_with(const std::string &prefix, Visit visit) const {
        if (utf8_char_count(prefix) == 1) {
            const uint32_t character = utf8_to_utf32(prefix).front();
            for (size_t nth = 0; nth < dictionary_.common_count(character); ++nth) {
                visit(dictionary_.common(character, nth));
            }
            return;
        }
        const JapaneseReadings range = dictionary_.starting_with(prefix);
        for (size_t index = range.first; index < range.last; ++index) {
            for (size_t nth = 0; nth < dictionary_.entry_count_of(index); ++nth) visit(dictionary_.entry(index, nth));
        }
    }

    static void keep(std::vector<Ranked> &found, size_t limit, int cost, const JapaneseEntry &word) {
        const auto worse = [](const Ranked &a, const Ranked &b) { return a.cost < b.cost; };
        if (found.size() == limit * 2) {
            if (cost >= found.front().cost) return;
            std::pop_heap(found.begin(), found.end(), worse);
            found.pop_back();
        }
        found.push_back({cost, std::string(word.surface), std::string(word.reading)});
        std::push_heap(found.begin(), found.end(), worse);
    }

    void whole(JapaneseMatches &out) {
        if (characters_.empty()) return;
        const Lattice lattice(dictionary_, characters_);
        const std::vector<State> paths = lattice.complete();
        const State &best = paths.front();
        out.best.push_back({best.text, text_, formed()});
        for (size_t i = 1; i < paths.size(); ++i) {
            if (!paths[i].known) continue;
            const bool near = paths[i].cost - best.cost <= kAlternativeMargin;
            auto &list = near && out.alternatives.size() < kAlternativeLimit ? out.alternatives : out.others;
            list.push_back({paths[i].text, text_, formed()});
        }
        const bool word = is_word(text_);
        out.katakana_first = !word && best.lone_mark && characters_.size() > 1;
        out.exact = words_reading(text_, kExactLimit, formed());
        longer(out);
        if (!word) complete(out, lattice);
        prefixes(out);
    }

    void longer(JapaneseMatches &out) const {
        std::vector<Ranked> found;
        each_starting_with(text_, [&](const JapaneseEntry &word) {
            if (word.reading.size() > text_.size() && word.reading.substr(0, text_.size()) == text_) {
                keep(found, kLongerLimit, word.cost, word);
            }
        });
        out.longer = cheapest(std::move(found), kLongerLimit, formed());
    }

    void complete(JapaneseMatches &out, const Lattice &lattice) const {
        std::vector<std::string> tails(characters_.size());
        std::string tail;
        for (size_t split = characters_.size(); split-- > 1;) {
            tail = characters_[split] + tail;
            tails[split] = tail;
        }
        std::vector<Ranked> found;
        for (size_t nth = 0; nth < dictionary_.auxiliary_count(); ++nth) {
            const JapaneseEntry helper = dictionary_.auxiliary(nth);
            const size_t length = utf8_char_count(helper.reading);
            for (size_t missing = 1; missing <= kMissingLimit && missing < length; ++missing) {
                const size_t typed = length - missing;
                if (typed >= characters_.size()) continue;
                const size_t split = characters_.size() - typed;
                if (!starts_with(helper.reading, tails[split])) continue;
                for (const State &head : lattice.at(split)) {
                    if (!head.known) continue;
                    const int cost = head.cost + dictionary_.connection(head.right, helper.left) + helper.cost +
                                     dictionary_.connection(helper.right, 0) + kMissingCost * static_cast<int>(missing);
                    found.push_back({cost, head.text + std::string(helper.surface), text_});
                }
            }
        }
        out.completions = cheapest(std::move(found), kCompletionLimit, formed());
    }

    void prefixes(JapaneseMatches &out) const {
        for (size_t i = breaks_.size(); i-- > 1;) {
            std::string head;
            for (size_t c = 0; c < breaks_[i - 1]; ++c) head += characters_[c];
            auto words = words_reading(head, kPrefixLimit, reading_.ends[i - 1]);
            out.prefixes.insert(out.prefixes.end(), words.begin(), words.end());
        }
    }

    void predict(JapaneseMatches &out) const {
        std::vector<Ranked> found;
        const size_t length = characters_.size();
        for (const auto &expansion : reading_.expansions) {
            const std::string prefix = text_ + expansion;
            const size_t spelled = length + utf8_char_count(expansion);
            each_starting_with(prefix, [&](const JapaneseEntry &word) {
                if (word.reading.substr(0, prefix.size()) != prefix) return;
                const size_t size = utf8_char_count(word.reading);
                const int beyond = static_cast<int>(size > spelled ? size - spelled : 0);
                keep(found, kPredictionLimit, edges(word) + kBeyondCost * beyond, word);
            });
        }
        out.longer = cheapest(std::move(found), kPredictionLimit, reading_.consumed_all);
        if (characters_.empty()) return;
        const std::vector<State> paths = Lattice(dictionary_, characters_).complete();
        for (const State &path : paths) {
            if (out.prefixes.size() > kAlternativeLimit) break;
            const bool best = &path == &paths.front();
            if (!best && (!path.known || path.cost - paths.front().cost > kAlternativeMargin)) continue;
            out.prefixes.push_back({path.text, text_, formed()});
        }
    }

    const JapaneseDictionary &dictionary_;
    const JapaneseReading &reading_;
    std::vector<std::string> characters_;
    std::vector<size_t> breaks_;
    std::string text_;
};

} // namespace

JapaneseMatches match_japanese(const JapaneseDictionary &dictionary, const JapaneseReading &reading) {
    return Matcher(dictionary, reading).run();
}

} // namespace msime
