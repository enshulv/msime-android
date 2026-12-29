#include "lookup/unfinished.h"

#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <functional>

namespace msime {

namespace {

constexpr size_t kAbbreviationWords = 8;
constexpr size_t kInitialSpellings = 256;
constexpr size_t kLeadingMatches = 6;
constexpr double kComposedScore = 30.0;
constexpr size_t kFollowingPlace = 2;
constexpr long long kCompletionOvertakes = 1000;
constexpr size_t kAnnotationLimit = 12;
constexpr size_t kPiecesComparedAcrossCuts = 24;

Tokenization tokens_of(const LooseCut &cut, size_t first, size_t count) {
    Tokenization out;
    for (size_t i = first; i < first + count; ++i) {
        out.tokens.push_back({cut[i].text, cut[i].kind != LoosePiece::Kind::Syllable, cut[i].letters});
    }
    return out;
}

bool has_stray(const LooseCut &cut, size_t first, size_t count) {
    const auto begin = cut.begin() + static_cast<std::ptrdiff_t>(first);
    return std::any_of(begin, begin + static_cast<std::ptrdiff_t>(count),
                       [](const LoosePiece &piece) { return piece.kind == LoosePiece::Kind::Stray; });
}

std::vector<std::string> initial_spellings(const Tokenization &tokens) {
    std::vector<std::string> out{""};
    for (const auto &token : tokens.tokens) {
        const std::string letters = token.letters.empty() ? token.text.substr(0, 1) : token.letters;
        if (out.size() * letters.size() > kInitialSpellings) return {};
        std::vector<std::string> next;
        next.reserve(out.size() * letters.size());
        for (const auto &head : out) {
            for (const char letter : letters) next.push_back(head + letter);
        }
        out = std::move(next);
    }
    return out;
}

struct Spelled {
    std::string initials;
    std::string key;
    bool abbreviated = false;
};

Spelled spelled_by(const Tokenization &tokens) {
    Spelled out;
    Segments typed;
    for (const auto &token : tokens.tokens) {
        out.initials.push_back(token.text[0]);
        typed.push_back(canonical_umlaut(token.text));
        out.abbreviated = out.abbreviated || token.initial;
    }
    out.key = join_key(typed);
    return out;
}

bool begins_a_longer_syllable(const std::string &tail) {
    const auto &syllables = intact_syllables();
    return std::any_of(syllables.begin(), syllables.end(), [&](const std::string &syllable) {
        return syllable.size() > tail.size() && starts_with(syllable, tail);
    });
}

const WordItem *heavier(const WordItem *best, const std::vector<const WordItem *> &items) {
    for (const auto *item : items) {
        if (!best || item->total_weight() > best->total_weight()) best = item;
    }
    return best;
}

bool ends_with(const std::string &input, const std::string &tail) {
    return input.size() >= tail.size() && input.compare(input.size() - tail.size(), tail.size(), tail) == 0;
}

size_t word_length_at(const Segments &syllables, size_t from, const std::u32string &text, const Dictionary &dict) {
    for (size_t to = syllables.size(); to > from + 1; --to) {
        const Segments span(syllables.begin() + static_cast<std::ptrdiff_t>(from),
                            syllables.begin() + static_cast<std::ptrdiff_t>(to));
        const std::string written = utf32_to_utf8(text.substr(from, to - from));
        const auto items = dict.lookup(join_key(span));
        if (std::any_of(items.begin(), items.end(), [&](const WordItem *item) { return item->value == written; })) {
            return to - from;
        }
    }
    return 0;
}

bool splits_one_unfinished_syllable(const Segments &syllables) {
    if (syllables.size() < 2) return false;
    const std::string merged = syllables[syllables.size() - 2] + syllables.back();
    return !is_complete_syllable(merged) && begins_a_longer_syllable(merged);
}

LooseCut merged_tail(const Segments &syllables) {
    LooseCut cut;
    size_t end = 0;
    for (size_t i = 0; i + 2 < syllables.size(); ++i) {
        end += syllables[i].size();
        cut.push_back({syllables[i], LoosePiece::Kind::Syllable, end});
    }
    const std::string merged = syllables[syllables.size() - 2] + syllables.back();
    cut.push_back({merged, LoosePiece::Kind::Unfinished, end + merged.size()});
    return cut;
}

void place(std::vector<Candidate> &out, Candidate row, size_t at) {
    std::vector<double> ahead;
    std::optional<double> own;
    for (const auto &candidate : out) {
        if (!candidate.whole) continue;
        if (candidate.text == row.text) {
            if (!candidate.respaced) own = candidate.score;
        } else {
            ahead.push_back(candidate.score);
        }
    }
    std::sort(ahead.begin(), ahead.end(), std::greater<>());
    at = std::min(at, ahead.size());
    if (own && at < ahead.size() && *own > ahead[at]) return;
    if (ahead.empty()) {
        row.score = own.value_or(row.score);
    } else {
        row.score = at == 0 ? ahead.front() + 1.0 : std::nextafter(ahead[at - 1], -HUGE_VAL);
    }
    out.erase(
        std::remove_if(out.begin(), out.end(), [&](const Candidate &candidate) { return candidate.text == row.text; }),
        out.end());
    out.insert(out.begin() + static_cast<std::ptrdiff_t>(std::min(at, out.size())), std::move(row));
}

} // namespace

const WordItem *heaviest_completion(const WordItem *best, Segments head, const std::string &tail,
                                    const Dictionary &dict) {
    head.emplace_back();
    for (const auto &syllable : intact_syllables()) {
        if (syllable.size() <= tail.size() || !starts_with(syllable, tail)) continue;
        head.back() = canonical_umlaut(syllable);
        best = heavier(best, dict.lookup(join_key(head)));
    }
    return best;
}

std::optional<Candidate> leading_phrase(const Candidate &sentence, const LooseCut &cut, const Dictionary &dict) {
    const Segments syllables = split_key(sentence.key);
    const std::u32string text = utf8_to_utf32(sentence.text);
    if (syllables.size() != text.size() || syllables.size() != cut.size()) return std::nullopt;
    const size_t first = word_length_at(syllables, 0, text, dict);
    if (first == 0) return std::nullopt;
    const size_t second = word_length_at(syllables, first, text, dict);
    const size_t length = first + second;
    if (second == 0 || length >= syllables.size()) return std::nullopt;
    Candidate row = sentence;
    row.text = utf32_to_utf8(text.substr(0, length));
    row.key = join_key({syllables.begin(), syllables.begin() + static_cast<std::ptrdiff_t>(length)});
    row.annotation = annotation_for_key(row.key);
    row.spelling.clear();
    row.source = Source::Quanpin;
    row.consumed_raw = static_cast<int>(cut[length - 1].end);
    row.whole = false;
    return row;
}

std::string annotation_for_key(const std::string &key) {
    if (key.size() > kAnnotationLimit) return {};
    std::string out;
    out.reserve(key.size());
    for (const char ch : key) {
        if (ch != '\'') out.push_back(ch);
    }
    return out;
}

void lift_completion(std::vector<Candidate> &out, const std::string &input, const std::vector<Segments> &typed,
                     const Dictionary &dict, const DecodeOptions &options) {
    if (!options.compose || options.accepts || options.exhaustive || typed.empty() || input.back() == '\'') return;
    const WordItem *exact = nullptr;
    for (const auto &syllables : typed) {
        Segments canonical;
        for (const auto &syllable : syllables) canonical.push_back(canonical_umlaut(syllable));
        exact = heavier(exact, dict.lookup(join_key(canonical)));
    }
    const long long typed_weight = exact ? exact->total_weight() : 0;

    const WordItem *best = nullptr;
    const Segments *unfinished = nullptr;
    for (const auto &syllables : typed) {
        if (syllables.size() >= 2) {
            if (ends_with(input, syllables.back())) {
                best = heaviest_completion(best, {syllables.begin(), syllables.end() - 1}, syllables.back(), dict);
            }
        }
        if (typed_weight == 0 && splits_one_unfinished_syllable(syllables)) {
            const std::string merged = syllables[syllables.size() - 2] + syllables.back();
            if (ends_with(input, merged)) {
                best = heaviest_completion(best, {syllables.begin(), syllables.end() - 2}, merged, dict);
            }
            unfinished = &syllables;
        }
    }

    if (best && best->total_weight() >= kCommonCompletion &&
        best->total_weight() >= kCompletionFollows * typed_weight) {
        Candidate row;
        row.text = best->value;
        row.key = best->key;
        row.source = Source::Prefix;
        row.annotation = annotation_for_key(best->key);
        row.score = kComposedScore;
        row.consumed_raw = static_cast<int>(input.size());
        row.weight = best->total_weight();
        row.added = best->added;
        row.whole = true;
        const bool leads = best->total_weight() >= kCompletionOvertakes * typed_weight;
        place(out, std::move(row), leads ? 0 : kFollowingPlace);
        return;
    }
    if (unfinished && unfinished->size() > 2 && options.sentence_enabled && input.find('\'') == std::string::npos) {
        if (auto row = composed_sentence({merged_tail(*unfinished)}, dict, options)) place(out, std::move(*row), 0);
    }
}

bool word_matches_tokens(const std::string &key, const Tokenization &t) {
    Segments segs = split_key(key);
    if (segs.size() != t.tokens.size()) return false;
    for (size_t i = 0; i < segs.size(); ++i) {
        const auto &token = t.tokens[i];
        const auto &seg = segs[i];
        if (seg.empty()) return false;
        if (!token.initial) {
            if (seg != canonical_umlaut(token.text)) return false;
        } else if (!token.letters.empty()) {
            if (token.letters.find(seg[0]) == std::string::npos) return false;
        } else if (token.text.size() == 1) {
            if (seg[0] != token.text[0]) return false;
        } else {
            if (!starts_with(seg, token.text)) return false;
        }
    }
    return true;
}

std::vector<SpanWord> words_for_tokens(const Dictionary &dict, const Tokenization &tokens) {
    const Spelled spelled = spelled_by(tokens);
    std::vector<SpanWord> out;
    if (spelled.abbreviated) {
        for (const auto &initials : initial_spellings(tokens)) {
            size_t taken = 0;
            for (const auto *item : dict.heaviest_jp(initials)) {
                if (!word_matches_tokens(item->key, tokens)) continue;
                out.push_back({item->value, item->key, item->sentence_weight()});
                if (++taken >= kAbbreviationWords) break;
            }
        }
        std::stable_sort(out.begin(), out.end(),
                         [](const SpanWord &a, const SpanWord &b) { return a.weight > b.weight; });
        if (out.size() > kAbbreviationWords) out.resize(kAbbreviationWords);
        return out;
    }
    for (const auto &item : dict.lookup(spelled.key)) {
        out.push_back({item->value, spelled.key, item->sentence_weight()});
        if (out.size() >= kAbbreviationWords) break;
    }
    return out;
}

std::vector<LeadingSpan> leading_spans(const LooseCut &cut, const Dictionary &dict, bool abbreviations) {
    std::vector<LeadingSpan> out;
    for (size_t count = 1; count < cut.size() && !has_stray(cut, 0, count); ++count) {
        const Tokenization tokens = tokens_of(cut, 0, count);
        const Spelled spelled = spelled_by(tokens);
        const int consumed = static_cast<int>(cut[count - 1].end);
        if (!spelled.abbreviated) {
            out.push_back({dict.lookup(spelled.key), spelled.key, Source::Quanpin, consumed});
            continue;
        }
        if (!abbreviations) continue;
        LeadingSpan span{{}, spelled.initials, Source::Jianpin, consumed};
        for (const auto *item : dict.heaviest_jp(spelled.initials)) {
            if (!word_matches_tokens(item->key, tokens)) continue;
            span.items.push_back(item);
            if (span.items.size() >= kLeadingMatches) break;
        }
        out.push_back(std::move(span));
    }
    return out;
}

std::optional<LikelySentence> likely_reading(const LooseCut &cut, const Dictionary &dict, SentenceSearch &search) {
    return search.compose(cut.size(), [&](size_t first, size_t count) {
        if (!has_stray(cut, first, count)) return words_for_tokens(dict, tokens_of(cut, first, count));
        std::vector<SpanWord> letter;
        if (count == 1) letter.push_back({cut[first].text, cut[first].text, 0});
        return letter;
    });
}

std::optional<Candidate> composed_sentence(const std::vector<LooseCut> &cuts, const Dictionary &dict,
                                           const DecodeOptions &options) {
    std::optional<LikelySentence> best;
    const LooseCut *read = nullptr;
    SentenceSearch search(dict, options);
    for (const auto &cut : cuts) {
        auto found = likely_reading(cut, dict, search);
        if (found && (!best || found->score > best->score)) {
            best = std::move(found);
            read = &cut;
        }
        if (cuts.front().size() > kPiecesComparedAcrossCuts) break;
    }
    if (!best) return std::nullopt;
    Candidate row;
    row.text = std::move(best->text);
    row.key = std::move(best->key);
    row.source = Source::Sentence;
    row.score = kComposedScore;
    row.consumed_raw = static_cast<int>(read->back().end);
    row.composed = true;
    if (options.sentence_badge) row.annotation = kSentenceBadge;
    const Segments syllables = split_key(row.key);
    for (size_t i = 0; i < read->size(); ++i) {
        const LoosePiece &piece = (*read)[i];
        if (!row.spelling.empty()) row.spelling.push_back(' ');
        const bool chosen = !piece.letters.empty() && i < syllables.size();
        row.spelling += chosen ? syllables[i].substr(0, 1) : piece.text;
    }
    return row;
}

bool recognises_any(const LooseCut &cut) {
    return std::any_of(cut.begin(), cut.end(),
                       [](const LoosePiece &piece) { return piece.kind != LoosePiece::Kind::Stray; });
}

bool abbreviates_inside(const LooseCut &cut) {
    return std::any_of(cut.begin(), cut.end() - 1,
                       [](const LoosePiece &piece) { return piece.kind == LoosePiece::Kind::Initial; });
}

} // namespace msime
