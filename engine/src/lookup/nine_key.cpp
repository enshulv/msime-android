#include "msime/lookup/nine_key.h"

#include "lookup/unfinished.h"
#include "msime/lookup/fuzzy.h"
#include "msime/lookup/lattice.h"
#include "msime/lookup/sentence.h"
#include "msime/resources/grid.h"
#include "msime/resources/language_model.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <optional>
#include <set>
#include <string>
#include <unordered_map>
#include <utility>

namespace msime {

namespace {

constexpr size_t kWordsPerReading = 24;
constexpr size_t kWordsPerHead = 128;
constexpr size_t kWordsPerShorterReading = 8;
constexpr size_t kFuzzyPaths = 6;
constexpr size_t kFuzzyVariants = 8;
constexpr size_t kWordsPerFuzzyReading = 4;
constexpr size_t kInitialsLimit = 64;
constexpr size_t kInitialsReachWithCounts = 512;
constexpr size_t kInitialCombinations = 1024;
constexpr double kSentenceSyllableCost = 3.0;
constexpr double kAlternativeMass = 1e-6;
constexpr size_t kAnnotationLimit = 12;
constexpr const char *kBadge = "〔Trigram〕";

const std::vector<std::string> &syllables_starting(const std::string &prefix) {
    static const auto table = [] {
        std::unordered_map<std::string, std::vector<std::string>> built;
        for (const auto &syllable : intact_syllables()) {
            const std::string canonical = canonical_umlaut(syllable);
            for (size_t size = 1; size <= syllable.size(); ++size) {
                auto &listed = built[syllable.substr(0, size)];
                if (std::find(listed.begin(), listed.end(), canonical) == listed.end()) listed.push_back(canonical);
            }
        }
        return built;
    }();
    static const std::vector<std::string> none;
    const auto found = table.find(prefix);
    return found == table.end() ? none : found->second;
}

std::string canonical_head(const std::vector<std::string> &syllables, size_t count) {
    Segments head;
    head.reserve(count);
    for (size_t i = 0; i < count; ++i) head.push_back(canonical_umlaut(syllables[i]));
    return join_key(head);
}

constexpr size_t kHeadReadings = 64;
constexpr size_t kShortWordSyllables = 3;

std::vector<std::string> head_readings(const std::vector<std::string> &syllables, size_t count) {
    std::vector<std::string> readings{""};
    for (size_t i = 0; i < count; ++i) {
        const std::vector<std::string> only{canonical_umlaut(syllables[i])};
        const auto &spelled = is_complete_syllable(syllables[i]) ? only : syllables_starting(syllables[i]);
        std::vector<std::string> next;
        for (const auto &reading : readings) {
            for (const auto &syllable : spelled) {
                if (next.size() >= kHeadReadings) break;
                next.push_back(reading.empty() ? syllable : reading + "'" + syllable);
            }
        }
        readings = std::move(next);
    }
    return readings;
}

std::string annotation_of(const std::string &key) {
    if (key.size() > kAnnotationLimit) return {};
    std::string out;
    for (const char ch : key) {
        if (ch != '\'') out.push_back(ch);
    }
    return out;
}

struct Shape {
    size_t covered = 0;
    size_t syllables = 1;
    bool complete = true;
    bool fuzzy = false;
    GridRowKind kind = GridRowKind::Word;
};

class Rows {
  public:
    Rows(const GridReading &reading, const Dictionary &dictionary) : reading_(reading), dictionary_(dictionary) {}

    std::vector<GridRow> take() { return std::move(rows_); }

    std::vector<GridRow> &listed() { return rows_; }

    void words(const std::string &key, const Shape &shape, size_t limit) {
        if (!seen_.emplace(key, shape.covered).second) return;
        const Source listed = shape.kind == GridRowKind::Initials ? Source::Jianpin
                              : shape.fuzzy                       ? Source::Fuzzy
                                                                  : Source::NineKey;
        size_t taken = 0;
        for (const auto *item : dictionary_.lookup(key)) {
            if (taken >= limit && !item->added) continue;
            add(item->value, key, listed, shape, item->total_weight(), item->score_weight());
            if (item->added) keep_added(shape);
            ++taken;
        }
    }

    void add(const std::string &text, const std::string &key, Source listed, const Shape &shape, int32_t weight,
             double mass) {
        const size_t raw =
            shape.covered < reading_.consumed_raw.size() ? reading_.consumed_raw[shape.covered] : reading_.typed_length;
        const bool whole = raw >= reading_.consumed_raw.back();
        GridRow row;
        row.candidate.text = text;
        row.candidate.key = key;
        row.candidate.source = listed;
        row.candidate.annotation = annotation_of(key);
        row.candidate.score = std::log10(std::max(mass, 0.0) + 1.0);
        row.candidate.consumed_raw = static_cast<int>(raw);
        row.candidate.whole = whole;
        row.candidate.weight = weight;
        row.kind = shape.kind;
        row.covered = shape.covered;
        row.syllables = shape.syllables - std::min(shape.syllables, reading_.locked.size());
        row.complete = shape.complete;
        row.fuzzy = shape.fuzzy;
        row.mass = mass;
        rows_.push_back(std::move(row));
    }

  private:
    void keep_added(const Shape &shape) {
        Candidate &candidate = rows_.back().candidate;
        candidate.added = true;
        candidate.spelled_out = candidate.whole && shape.complete && !shape.fuzzy && shape.kind == GridRowKind::Word;
    }

    const GridReading &reading_;
    const Dictionary &dictionary_;
    std::set<std::pair<std::string, size_t>> seen_;
    std::vector<GridRow> rows_;
};

void add_path(Rows &rows, const GridPath &path, size_t locked_codes, bool spelled_only, bool whole_only) {
    const size_t count = path.syllables.size();
    const std::string &last = path.syllables.back();
    const std::string typed = canonical_umlaut(last);
    const size_t covered = path.covered();
    const bool whole_syllable = is_complete_syllable(last);
    const bool as_typed = whole_syllable && (covered <= locked_codes || (spelled_only && count <= kShortWordSyllables));
    const std::vector<std::string> only{typed};
    for (const auto &head : head_readings(path.syllables, count - 1)) {
        for (const auto &tail : as_typed ? only : syllables_starting(last)) {
            const std::string key = head.empty() ? tail : head + "'" + tail;
            const bool complete = path.tail_complete && tail == typed;
            rows.words(key, Shape{covered, count, complete, false, GridRowKind::Word}, kWordsPerReading);
        }
    }
    size_t shorter = 0;
    for (size_t size = 1; !whole_only && size < count; ++size) {
        shorter += path.syllables[size - 1].size();
        for (const auto &reading : head_readings(path.syllables, size)) {
            rows.words(reading, Shape{shorter, size, true, false, GridRowKind::Word}, kWordsPerShorterReading);
        }
    }
}

void add_sentence(Rows &rows, const GridPath &path, const Dictionary &dictionary) {
    if (!path.tail_complete) return;
    const auto sentence = decode_sentence(path.syllables, dictionary);
    if (!sentence) return;
    const size_t count = path.syllables.size();
    const Shape shape{path.covered(), count, true, false, GridRowKind::Sentence};
    rows.add(sentence->text, sentence->key, Source::Sentence, shape, sentence->weight,
             sentence->score - kSentenceSyllableCost * static_cast<double>(count));
}

void add_fuzzy(Rows &rows, const GridPath &path, const std::vector<std::string> &locked, uint32_t rules) {
    if (!path.tail_complete) return;
    const std::string typed = canonical_head(path.syllables, path.syllables.size());
    for (const auto &variant : fuzzy_segment_variants(path.syllables, rules, kFuzzyVariants)) {
        const std::string key = canonical_head(variant, variant.size());
        if (key == typed || !std::equal(locked.begin(), locked.end(), variant.begin())) continue;
        rows.words(key, Shape{path.covered(), variant.size(), true, true, GridRowKind::Word}, kWordsPerFuzzyReading);
    }
}

constexpr size_t kComposedPaths = 8;

LooseCut cut_of(const GridPath &path, const GridReading &reading, KeyGrid grid) {
    LooseCut cut;
    size_t end = 0;
    for (const auto &syllable : path.syllables) {
        LoosePiece piece{syllable, LoosePiece::Kind::Syllable, end + syllable.size()};
        if (!is_complete_syllable(syllable)) {
            piece.kind = LoosePiece::Kind::Initial;
            if (syllable.size() == 1 && end < reading.typed_codes.size() && !reading.typed_precise[end]) {
                for (const char letter : grid_letters(grid, reading.typed_codes[end])) {
                    if (letter != 'i' && letter != 'u' && letter != 'v') piece.letters.push_back(letter);
                }
            }
        }
        end = piece.end;
        cut.push_back(std::move(piece));
    }
    return cut;
}

void compose_whole(Rows &rows, const GridReading &reading, const SessionOptions &options, const Dictionary &dictionary,
                   const LanguageModel *model, SentenceClock clock) {
    const size_t keys = reading.typed_codes.size();
    const auto &listed = rows.listed();
    const bool covered =
        std::any_of(listed.begin(), listed.end(), [keys](const GridRow &row) { return row.covered == keys; });
    if (keys == 0 || covered) return;
    const std::vector<LooseCut> cuts = whole_grid_cuts(reading, options);
    if (cuts.empty()) return;
    DecodeOptions decode;
    decode.model = model;
    decode.clock = clock;
    decode.sentence_bonus = 0.0;
    const auto sentence = composed_sentence(cuts, dictionary, decode);
    if (!sentence) return;
    const Shape shape{keys, split_key(sentence->key).size(), true, false, GridRowKind::Sentence};
    rows.add(sentence->text, sentence->key, Source::Sentence, shape, sentence->weight, 0.0);
    rows.listed().back().candidate.composed = true;
    rows.listed().back().candidate.spelling = sentence->spelling;
}

constexpr size_t kGuessedSentenceSyllables = 4;

const GridRow *leading_sentence(const std::vector<GridRow> &rows, size_t keys) {
    const GridRow *best = nullptr;
    for (const auto &row : rows) {
        if (row.kind == GridRowKind::Sentence && row.covered == keys && (!best || row.mass > best->mass)) best = &row;
    }
    return best;
}

struct LastWord {
    const WordItem *item = nullptr;
    const GridPath *path = nullptr;
};

bool keeps_the_shown_character(const GridRow &settled, const Segments &read, const std::string &word) {
    const std::u32string text = utf8_to_utf32(settled.candidate.text);
    if (read.size() < 2 || text.size() != read.size()) return false;
    return word.rfind(utf32_to_utf8(text.substr(read.size() - 2, 1)), 0) == 0;
}

void complete_last_word(Rows &rows, const GridReading &reading, const Dictionary &dictionary) {
    const size_t keys = reading.codes.size();
    if (reading.typed_codes.size() != keys || !reading.locked.empty()) return;
    const auto &listed = rows.listed();
    const bool spelled = std::any_of(listed.begin(), listed.end(), [keys](const GridRow &row) {
        return row.kind == GridRowKind::Word && row.covered == keys;
    });
    if (spelled) return;
    LastWord best;
    long long typed = 0;
    size_t fewest = keys;
    for (const auto &path : reading.paths) {
        if (path.covered() == keys) fewest = std::min(fewest, path.syllables.size());
    }
    const GridRow *settled = leading_sentence(rows.listed(), keys);
    const Segments read = settled ? split_key(settled->candidate.key) : Segments{};
    const bool long_sentence = fewest > kGuessedSentenceSyllables;
    if (long_sentence && (!settled || read.size() != fewest)) return;
    for (const auto &path : reading.paths) {
        const size_t count = path.syllables.size();
        if (count < 3 || count != fewest || path.covered() != keys) continue;
        const std::string tail = canonical_umlaut(path.syllables.back());
        const std::string before = canonical_umlaut(path.syllables[count - 2]);
        if (!is_complete_syllable(before)) continue;
        if (long_sentence && !std::equal(read.begin(), read.end() - 1, path.syllables.begin(),
                                         [](const std::string &settled_syllable, const std::string &syllable) {
                                             return settled_syllable == canonical_umlaut(syllable);
                                         })) {
            continue;
        }
        if (path.tail_complete) {
            for (const auto *item : dictionary.lookup(before + "'" + tail)) {
                typed = std::max<long long>(typed, item->total_weight());
            }
        }
        const WordItem *found = heaviest_completion(best.item, {before}, tail, dictionary);
        if (found != best.item) best = LastWord{found, &path};
    }
    if (!best.item || best.item->total_weight() < kCommonCompletion ||
        best.item->total_weight() < kCompletionFollows * typed) {
        return;
    }
    const std::vector<std::string> head(best.path->syllables.begin(), best.path->syllables.end() - 2);
    if (!std::all_of(head.begin(), head.end(), [](const std::string &s) { return is_complete_syllable(s); })) return;
    const auto sentence = head.size() > 1 ? decode_sentence(head, dictionary) : std::nullopt;
    std::string text;
    std::string key;
    if (sentence) {
        text = sentence->text;
        key = sentence->key;
    } else {
        const auto words = dictionary.lookup(canonical_head(head, head.size()));
        if (words.empty()) return;
        text = words.front()->value;
        key = canonical_head(head, head.size());
    }
    if (long_sentence && !keeps_the_shown_character(*settled, read, best.item->value)) return;
    if (settled && settled->candidate.text.rfind(text, 0) != 0) return;
    if (settled) {
        if (read.size() >= 2) {
            const auto spelled = dictionary.lookup(read[read.size() - 2] + "'" + read.back());
            const long long held = spelled.empty() ? 0 : spelled.front()->total_weight();
            if (held > 0 && best.item->total_weight() < kCompletionFollows * held) return;
        }
    }
    text += best.item->value;
    key += "'" + best.item->key;

    double top = 0;
    for (const auto &row : rows.listed()) {
        if (row.kind == GridRowKind::Sentence) top = std::max(top, row.mass);
    }
    const bool leads = settled || best.item->total_weight() >= kCompletionLeads * typed;
    const Shape shape{keys, best.path->syllables.size(), true, false, GridRowKind::Sentence};
    rows.add(text, key, Source::Sentence, shape, best.item->total_weight(), leads ? top + 2.0 : top - 1e-6);
    Candidate &row = rows.listed().back().candidate;
    row.composed = true;
    for (const auto &syllable : best.path->syllables) {
        if (!row.spelling.empty()) row.spelling.push_back(' ');
        row.spelling += syllable;
    }
}

void choose_with_model(Rows &rows, const GridReading &reading, const SessionOptions &options,
                       const Dictionary &dictionary, const LanguageModel &model, SentenceClock clock) {
    DecodeOptions decode;
    decode.model = &model;
    decode.clock = clock;
    decode.sentence_show_next = options.sentence_show_next_on_duplicate;
    decode.sentence_bonus = 0.0;
    SentenceSearch search(dictionary, decode);
    for (const auto &path : reading.paths) {
        if (path.tail_complete) search.add(path.syllables, 0);
    }
    auto &listed = rows.listed();
    const auto chosen = search.settle([&](const std::string &text) {
        return std::any_of(listed.begin(), listed.end(), [&](const GridRow &row) {
            return row.kind != GridRowKind::Sentence && row.candidate.whole && row.candidate.text == text;
        });
    });
    if (search.timed_out()) return;

    std::optional<double> leading;
    for (const auto &row : listed) {
        if (row.kind == GridRowKind::Sentence) leading = leading ? std::max(*leading, row.mass) : row.mass;
    }
    listed.erase(std::remove_if(listed.begin(), listed.end(),
                                [](const GridRow &row) { return row.kind == GridRowKind::Sentence; }),
                 listed.end());
    if (chosen.empty()) return;
    const Candidate &sentence = chosen.front();
    for (const auto &path : reading.paths) {
        const size_t count = path.syllables.size();
        if (!path.tail_complete || canonical_head(path.syllables, count) != sentence.key) continue;
        const Shape shape{path.covered(), count, true, false, GridRowKind::Sentence};
        const double own = sentence.weight / 1000.0 - kSentenceSyllableCost * static_cast<double>(count);
        for (size_t place = 0; place < chosen.size(); ++place) {
            const double mass = leading.value_or(own) - kAlternativeMass * static_cast<double>(place);
            rows.add(chosen[place].text, sentence.key, Source::Sentence, shape, sentence.weight, mass);
        }
        return;
    }
}

std::vector<std::string> initial_combinations(const GridReading &reading, KeyGrid grid) {
    std::vector<std::string> combinations{""};
    for (size_t i = 0; i < reading.codes.size(); ++i) {
        std::string letters;
        for (const char letter : grid_letters(grid, reading.codes[i])) {
            const bool allowed = !reading.precise[i] || reading.precise[i] == letter;
            if (allowed && letter != 'i' && letter != 'u' && letter != 'v') letters.push_back(letter);
        }
        if (letters.empty() || combinations.size() * letters.size() > kInitialCombinations) return {};
        std::vector<std::string> next;
        next.reserve(combinations.size() * letters.size());
        for (const auto &combination : combinations) {
            for (const char letter : letters) next.push_back(combination + letter);
        }
        combinations = std::move(next);
    }
    return combinations;
}

bool allows_initials(const GridReading &reading) {
    const size_t keys = reading.codes.size();
    if (keys < 2 || !reading.locked.empty() || reading.initial) return false;
    if (reading.cuts.empty()) return true;
    for (size_t at = 1; at < keys; ++at) {
        if (std::find(reading.cuts.begin(), reading.cuts.end(), at) == reading.cuts.end()) return false;
    }
    return true;
}

void keep_heaviest(std::vector<const WordItem *> &words, const UserDictionary *personal) {
    const auto heavier = [](const WordItem *a, const WordItem *b) {
        if (a->score_weight() != b->score_weight()) return a->score_weight() > b->score_weight();
        return a->value < b->value;
    };
    const bool counted = personal && personal->has_personal_counts();
    const size_t reach = std::min(counted ? kInitialsReachWithCounts : kInitialsLimit, words.size());
    std::partial_sort(words.begin(), words.begin() + static_cast<std::ptrdiff_t>(reach), words.end(), heavier);
    words.resize(reach);
    if (counted) {
        std::stable_partition(words.begin(), words.end(),
                              [&](const WordItem *item) { return personal->personal_count(item->value) > 0; });
    }
    words.resize(std::min(kInitialsLimit, words.size()));
}

void add_initials(Rows &rows, const GridReading &reading, KeyGrid grid, const Dictionary &dictionary,
                  const UserDictionary *personal) {
    if (!allows_initials(reading)) return;
    const size_t keys = reading.codes.size();
    const Shape shape{keys, keys, true, false, GridRowKind::Initials};
    std::vector<const WordItem *> words;
    for (const auto &initials : initial_combinations(reading, grid)) {
        for (const auto *item : dictionary.lookup_jp(initials)) {
            if (split_key(item->key).size() == keys) words.push_back(item);
        }
    }
    keep_heaviest(words, personal);
    for (const auto *item : words) {
        rows.add(item->value, item->key, Source::Jianpin, shape, item->total_weight(), item->score_weight());
    }
}

} // namespace

std::vector<LooseCut> whole_grid_cuts(const GridReading &reading, const SessionOptions &options) {
    const size_t keys = reading.typed_codes.size();
    std::vector<LooseCut> cuts;
    if (reading.spelled.covered() == keys) cuts.push_back(cut_of(reading.spelled, reading, options.grid));
    for (const auto &path : reading.paths) {
        if (cuts.size() >= kComposedPaths) break;
        if (path.covered() == keys) cuts.push_back(cut_of(path, reading, options.grid));
    }
    if (!options.jianpin_enabled) {
        cuts.erase(std::remove_if(cuts.begin(), cuts.end(), abbreviates_inside), cuts.end());
    }
    return cuts;
}

std::vector<GridRow> grid_rows(const GridReading &reading, const SessionOptions &options, const Dictionary &dictionary,
                               const LanguageModel *model, const UserDictionary *personal, SentenceClock clock) {
    Rows rows(reading, dictionary);
    size_t locked_codes = 0;
    for (const auto &syllable : reading.locked) locked_codes += syllable.size();
    for (size_t i = 0; i < reading.paths.size(); ++i) {
        const GridPath &path = reading.paths[i];
        add_path(rows, path, locked_codes, options.nine_key_precise, reading.whole_only);
        if (options.sentence_enabled) add_sentence(rows, path, dictionary);
        if (options.fuzzy_rules != 0 && i < kFuzzyPaths) add_fuzzy(rows, path, reading.locked, options.fuzzy_rules);
    }
    if (options.sentence_enabled && model && model->loaded())
        choose_with_model(rows, reading, options, dictionary, *model, clock);
    for (const auto &head : reading.heads) {
        rows.words(canonical_umlaut(head), Shape{head.size(), 1, true, false, GridRowKind::Word}, kWordsPerHead);
    }
    if (options.jianpin_enabled) add_initials(rows, reading, options.grid, dictionary, personal);
    if (options.sentence_enabled) {
        compose_whole(rows, reading, options, dictionary, model, clock);
        complete_last_word(rows, reading, dictionary);
    }
    if (options.sentence_source_badge) {
        for (auto &row : rows.listed()) {
            if (row.kind == GridRowKind::Sentence) row.candidate.annotation = kBadge;
        }
    }
    return rows.take();
}

} // namespace msime
