#include "lookup/correction.h"

#include <algorithm>
#include <cmath>
#include <functional>
#include <limits>
#include <optional>

namespace msime {

namespace {

constexpr double kBase = 20.0;
constexpr double kPerError = 4.0;
constexpr double kPerCost = 0.25;
constexpr double kPartialBase = 1.0;
constexpr double kSentenceStep = 0.01;
constexpr double kFrequencyScale = 0.01;
constexpr double kLearnedFloor = 0.1;
constexpr size_t kWordsPerReading = 8;
constexpr size_t kPrefixWords = 6;
constexpr int64_t kAbbreviationRarity = 1000;
constexpr double kYieldStep = 0.1;
constexpr double kYieldedOrder = 0.001;
constexpr double kBehindStep = 0.000001;
constexpr size_t kShortestSwapped = 5;
constexpr size_t kShortestSwappedSentence = 8;
constexpr size_t kLettersAfterASentenceSwap = 4;
constexpr size_t kLongestSwapped = 64;
constexpr size_t kSwappedCuts = 4;
constexpr size_t kBrokenSyllableLetters = 2;
constexpr int kCommonSwappedWord = 10000;
constexpr int64_t kTypedWordShare = 10;
constexpr size_t kSpelledKept = 3;
constexpr size_t kRespacedAhead = 2;

double tier(const CorrectedReading &reading) {
    return kBase - kPerError * reading.errors - kPerCost * reading.cost;
}

double frequency(double weight) {
    return std::min(kLearnedFloor, kFrequencyScale * std::log10(std::max(weight, 0.0) + 1.0));
}

[[maybe_unused]] const WordItem &word(const WordItem &item) {
    return item;
}
[[maybe_unused]] const WordItem &word(const WordItem *item) {
    return *item;
}

std::string canonical_key_of(const Segments &syllables, size_t count) {
    Segments canonical;
    for (size_t i = 0; i < count; ++i) canonical.push_back(canonical_umlaut(syllables[i]));
    return join_key(canonical);
}

std::string spelled_as_typed(const std::string &input, const std::vector<int> &offsets) {
    std::string out;
    int start = 0;
    for (const int end : offsets) {
        if (!out.empty()) out.push_back(' ');
        out += input.substr(static_cast<size_t>(start), static_cast<size_t>(end - start));
        start = end;
    }
    return out;
}

constexpr const char *kVulgar[] = {"傻逼",   "傻屄",   "煞笔", "傻叉",   "装逼", "逼养",   "妈逼",
                                   "鸡巴",   "婊子",   "肏",   "屄",     "操你", "日你妈", "狗日的",
                                   "草泥马", "他妈的", "贱人", "王八蛋", "脑残"};

bool learned_word(const Dictionary &dict, const Candidate &candidate) {
    const auto entries = dict.lookup(candidate.key);
    return std::any_of(entries.begin(), entries.end(), [&](const auto &entry) {
        return word(entry).value == candidate.text && word(entry).effective >= 0;
    });
}

struct Builder {
    const std::string &input;
    const Dictionary &dict;
    const DecodeOptions &options;
    std::vector<Candidate> out;

    void add_whole(const CorrectedReading &reading, const std::string &text, const std::string &key, double score,
                   int32_t weight, double learned = 0) {
        Candidate candidate = corrected_candidate(input, reading, text, key, options);
        candidate.score = score;
        candidate.weight = weight;
        if (learned > 0) {
            candidate.score += kLearnedFloor + frequency(learned) / 2;
            candidate.is_user = true;
        }
        out.push_back(std::move(candidate));
    }

    bool add_words(const CorrectedReading &reading) {
        const std::string key = canonical_key_of(reading.syllables, reading.syllables.size());
        const size_t before = out.size();
        size_t taken = 0;
        for (const auto &entry : dict.lookup(key)) {
            const WordItem &item = word(entry);
            add_whole(reading, item.value, key, tier(reading) + frequency(item.score_weight()),
                      static_cast<int32_t>(item.score_weight()), item.effective < 0 ? 0 : item.score_weight());
            if (++taken >= kWordsPerReading) break;
        }
        return out.size() > before;
    }

    void add_sentence(const CorrectedReading &reading) {
        if (!options.sentence_enabled || reading.syllables.size() < 2) return;
        DecodeOptions plain = options;
        plain.fuzzy_rules = 0;
        for (const auto &candidate : decode_readings({reading.syllables}, {}, 0, dict, plain)) {
            if (candidate.source != Source::Sentence) continue;
            add_whole(reading, candidate.text, candidate.key, tier(reading) - kSentenceStep, candidate.weight);
        }
    }

    void add_leading_words(const CorrectedReading &reading) {
        for (size_t count = 1; count < reading.syllables.size(); ++count) {
            const std::string key = canonical_key_of(reading.syllables, count);
            size_t taken = 0;
            for (const auto &entry : dict.lookup(key)) {
                const WordItem &item = word(entry);
                const double score = kPartialBase + tier(reading) / kBase + frequency(item.score_weight());
                Candidate row;
                row.text = item.value;
                row.key = key;
                row.source = Source::Correction;
                row.respaced = reading.respaced;
                row.score = score;
                row.consumed_raw = reading.offsets[count - 1];
                row.whole = false;
                row.weight = item.weight;
                out.push_back(std::move(row));
                if (++taken >= kPrefixWords) break;
            }
        }
    }
};

bool swap_settles_the_tail(const std::string &input, const std::string &swapped, size_t at, const Segments &syllables) {
    if (at + 2 != input.size()) return true;
    if (syllables.back().size() < 2) return false;
    const auto closes = [](char letter) { return letter == 'n' || letter == 'g'; };
    return !closes(input.back()) || closes(swapped.back());
}

struct SwappedWord {
    CorrectedReading reading;
    std::string key;
    const WordItem *item = nullptr;

    bool beats(const SwappedWord &other) const {
        if (!other.item) return true;
        if (reading.syllables.size() != other.reading.syllables.size()) {
            return reading.syllables.size() < other.reading.syllables.size();
        }
        return item->total_weight() > other.item->total_weight();
    }
};

CorrectedReading swapped_reading(const Segments &syllables) {
    CorrectedReading reading;
    reading.syllables = syllables;
    reading.errors = 1;
    int end = 0;
    for (const auto &syllable : syllables) {
        end += static_cast<int>(syllable.size());
        reading.offsets.push_back(end);
    }
    return reading;
}

bool is_vowel(char letter) {
    return std::string("aeiouv").find(letter) != std::string::npos;
}

bool reads_before(const std::string &input, size_t tail) {
    return !enumerate_segmentations(input.substr(0, input.size() - tail), 1).empty();
}

bool syllable_still_being_typed(const std::string &input) {
    const char last = input.back();
    const char before = input[input.size() - 2];
    if (is_vowel(last)) return !is_vowel(before) && reads_before(input, 2);
    if (last == 'n' || last == 'g') return false;
    const bool two_letters = last == 'h' && std::string("zcs").find(before) != std::string::npos;
    return reads_before(input, two_letters ? 2 : 1);
}

SwappedWord common_word_one_swap_away(const std::string &input, const Dictionary &dict) {
    SwappedWord best;
    for (size_t i = 0; i + 1 < input.size(); ++i) {
        if (input[i] == input[i + 1]) continue;
        std::string swapped = input;
        std::swap(swapped[i], swapped[i + 1]);
        for (const auto &syllables : enumerate_segmentations(swapped, kSwappedCuts)) {
            if (!swap_settles_the_tail(input, swapped, i, syllables)) continue;
            const std::string key = canonical_key_of(syllables, syllables.size());
            for (const auto &entry : dict.lookup(key)) {
                const WordItem &item = word(entry);
                if (item.total_weight() < kCommonSwappedWord || is_vulgar(item.value)) continue;
                SwappedWord found{swapped_reading(syllables), key, &item};
                if (found.beats(best)) best = std::move(found);
            }
        }
    }
    return best;
}

bool listed_word(const Dictionary &dict, const Candidate &candidate) {
    const auto entries = dict.lookup(candidate.key);
    return std::any_of(entries.begin(), entries.end(),
                       [&](const auto &entry) { return word(entry).value == candidate.text; });
}

bool one_slip_apart(const std::string &typed, const std::string &key) {
    std::string meant = key;
    meant.erase(std::remove(meant.begin(), meant.end(), '\''), meant.end());
    const auto [at, other] = std::mismatch(typed.begin(), typed.end(), meant.begin(), meant.end());
    const std::string_view left(typed.data() + (at - typed.begin()), static_cast<size_t>(typed.end() - at));
    const std::string_view right(meant.data() + (other - meant.begin()), static_cast<size_t>(meant.end() - other));
    if (left.empty() || right.empty()) return left.size() + right.size() <= 1;
    if (left.substr(1) == right.substr(1)) return adjacent_keys(left[0], right[0]);
    if (left.substr(1) == right || left == right.substr(1)) return true;
    return left.size() > 1 && right.size() > 1 && left[0] == right[1] && left[1] == right[0] &&
           left.substr(2) == right.substr(2);
}

struct SwappedSentence {
    CorrectedReading reading;
    std::optional<Candidate> row;

    bool beats(const SwappedSentence &other) const {
        if (!other.row) return true;
        if (reading.syllables.size() != other.reading.syllables.size()) {
            return reading.syllables.size() < other.reading.syllables.size();
        }
        return row->score > other.row->score;
    }
};

struct TypedReading {
    size_t initials = 0;
    bool stray = false;
};

TypedReading read_as_typed(const std::string &input) {
    TypedReading read;
    const auto cuts = loose_segmentations(input);
    if (cuts.empty()) return read;
    for (const auto &piece : cuts.front()) {
        read.initials += piece.kind == LoosePiece::Kind::Initial ? 1 : 0;
        read.stray = read.stray || piece.kind == LoosePiece::Kind::Stray;
    }
    return read;
}

bool repairs_more_than_one_abbreviation(const TypedReading &typed, const std::string &swapped) {
    return typed.stray || typed.initials >= read_as_typed(swapped).initials + kBrokenSyllableLetters;
}

SwappedSentence sentence_one_swap_away(const std::string &input, const Dictionary &dict, const DecodeOptions &options) {
    DecodeOptions plain = options;
    plain.fuzzy_rules = 0;
    const TypedReading typed = read_as_typed(input);
    SwappedSentence best;
    for (size_t i = 0; i + kLettersAfterASentenceSwap < input.size(); ++i) {
        if (input[i] == input[i + 1]) continue;
        std::string swapped = input;
        std::swap(swapped[i], swapped[i + 1]);
        const auto cuts = enumerate_segmentations(swapped, kSwappedCuts);
        if (cuts.empty() || !repairs_more_than_one_abbreviation(typed, swapped)) continue;
        for (const auto &syllables : cuts) {
            for (auto &candidate : decode_readings({syllables}, {}, 0, dict, plain)) {
                if (candidate.source != Source::Sentence || !candidate.whole) continue;
                SwappedSentence found{swapped_reading(syllables), std::move(candidate)};
                if (found.beats(best)) best = std::move(found);
                break;
            }
        }
    }
    return best;
}

bool a_listed_word_already_reads_it(const std::vector<Candidate> &candidates, const Dictionary &dict) {
    return std::any_of(candidates.begin(), candidates.end(), [&](const Candidate &candidate) {
        if (!candidate.whole || candidate.source == Source::Sentence) return false;
        if (candidate.source != Source::Correction && candidate.weight < kCommonSwappedWord) return false;
        return listed_word(dict, candidate);
    });
}

} // namespace

Candidate corrected_candidate(const std::string &input, const CorrectedReading &reading, const std::string &text,
                              const std::string &key, const DecodeOptions &options) {
    Candidate candidate;
    candidate.text = text;
    candidate.key = key;
    candidate.source = Source::Correction;
    candidate.consumed_raw = static_cast<int>(input.size());
    candidate.marked = options.correction_marker;
    candidate.respaced = reading.respaced;
    candidate.spelling = spelled_as_typed(input, reading.offsets);
    return candidate;
}

std::vector<Candidate> decode_corrections(const std::string &input, const Dictionary &dict,
                                          const DecodeOptions &options) {
    CorrectionRules rules = options.correction;
    if (!options.compose) rules.deletion = rules.insertion = false;
    if (!rules.any() || is_intentional_spelling(input)) return {};
    Builder builder{input, dict, options, {}};
    const auto readings = correct_readings(input, rules);
    bool found_word = false;
    for (const auto &reading : readings) {
        found_word = builder.add_words(reading) || found_word;
        builder.add_leading_words(reading);
    }
    const auto plainest =
        std::min_element(readings.begin(), readings.end(), [](const CorrectedReading &a, const CorrectedReading &b) {
            if (a.errors != b.errors) return a.errors < b.errors;
            return a.syllables.size() < b.syllables.size();
        });
    if (!found_word && plainest != readings.end()) builder.add_sentence(*plainest);
    return std::move(builder.out);
}

bool spells_syllables_and_initials(const LooseCut &cut) {
    return std::all_of(cut.begin(), cut.end(),
                       [](const LoosePiece &piece) { return piece.kind != LoosePiece::Kind::Stray; });
}

void yield_to_spelled_reading(std::vector<Candidate> &candidates, const std::string &input, const Dictionary &dict) {
    const auto cuts = loose_segmentations(input);
    if (cuts.empty() || !spells_syllables_and_initials(cuts.front())) return;
    const Candidate *read = nullptr;
    for (const auto &candidate : candidates) {
        if (!candidate.whole || candidate.source == Source::Correction) continue;
        if (!read || candidate.score > read->score) read = &candidate;
    }
    if (!read) return;
    const double pivot = read->score;
    const bool composed = read->source == Source::Sentence;
    for (auto &candidate : candidates) {
        if (candidate.source != Source::Correction || !candidate.whole) continue;
        if (!listed_word(dict, candidate) || !one_slip_apart(input, candidate.key)) {
            candidate.score = pivot - kBehindStep * (kBase - candidate.score);
        } else if (composed) {
            candidate.score = pivot + 1.0 + kBehindStep * candidate.score;
        }
    }
}

void lead_with_one_swap(std::vector<Candidate> &candidates, const std::string &input, const Dictionary &dict,
                        const DecodeOptions &options) {
    if (!options.correction.transposition || input.size() < kShortestSwapped || input.size() > kLongestSwapped) return;
    if (input.find('\'') != std::string::npos || !enumerate_segmentations(input, 1).empty()) return;
    if (syllable_still_being_typed(input)) return;
    const SwappedWord found = common_word_one_swap_away(input, dict);
    if (found.item) {
        Candidate row = corrected_candidate(input, found.reading, found.item->value, found.key, options);
        row.weight = found.item->total_weight();
        lead_with_correction(candidates, std::move(row), dict, true);
        return;
    }
    if (!options.sentence_enabled || input.size() < kShortestSwappedSentence) return;
    if (a_listed_word_already_reads_it(candidates, dict)) return;
    const SwappedSentence sentence = sentence_one_swap_away(input, dict, options);
    if (!sentence.row || is_vulgar(sentence.row->text)) return;
    Candidate row = corrected_candidate(input, sentence.reading, sentence.row->text, sentence.row->key, options);
    row.weight = sentence.row->weight;
    lead_with_correction(candidates, std::move(row), dict, true);
}

bool is_vulgar(const std::string &text) {
    return std::any_of(std::begin(kVulgar), std::end(kVulgar),
                       [&](const char *term) { return text.find(term) != std::string::npos; });
}

void drop_vulgar_corrections(std::vector<Candidate> &candidates) {
    candidates.erase(std::remove_if(candidates.begin(), candidates.end(),
                                    [](const Candidate &candidate) {
                                        return candidate.source == Source::Correction && is_vulgar(candidate.text);
                                    }),
                     candidates.end());
}

void lead_with_correction(std::vector<Candidate> &candidates, Candidate row, const Dictionary &dict,
                          bool yields_to_abbreviations) {
    double first = -std::numeric_limits<double>::infinity();
    double learned = std::numeric_limits<double>::infinity();
    bool abbreviated = false;
    for (const auto &candidate : candidates) {
        if (!candidate.whole) continue;
        first = std::max(first, candidate.score);
        if (candidate.source == Source::Correction) continue;
        if (learned_word(dict, candidate)) learned = std::min(learned, candidate.score);
        abbreviated = abbreviated || (yields_to_abbreviations && candidate.source == Source::Jianpin &&
                                      candidate.weight * kTypedWordShare >= row.weight && listed_word(dict, candidate));
    }
    const bool held = learned < std::numeric_limits<double>::infinity();
    if (!held && !abbreviated) {
        put_first(candidates, std::move(row));
        return;
    }
    if (held) {
        for (auto &candidate : candidates) {
            if (candidate.whole && candidate.source == Source::Correction && candidate.score >= learned) {
                candidate.score = learned - kBehindStep * (kBase - std::min(candidate.score - learned, 1.0));
            }
        }
    }
    const auto same = std::find_if(candidates.begin(), candidates.end(),
                                   [&](const Candidate &candidate) { return candidate.text == row.text; });
    if (same != candidates.end()) {
        if (same->whole && same->source != Source::Correction) return;
        candidates.erase(same);
    }
    row.score = std::min(first, learned) - kBehindStep;
    candidates.push_back(std::move(row));
}

void put_first(std::vector<Candidate> &candidates, Candidate row) {
    double ahead = kBase;
    for (const auto &candidate : candidates) {
        if (candidate.whole) ahead = std::max(ahead, candidate.score);
    }
    row.score = ahead + 1.0;
    candidates.erase(std::remove_if(candidates.begin(), candidates.end(),
                                    [&](const Candidate &candidate) { return candidate.text == row.text; }),
                     candidates.end());
    candidates.insert(candidates.begin(), std::move(row));
}

void keep_respaced_behind_the_spelled_reading(std::vector<Candidate> &candidates, const std::string &input) {
    if (!is_complete_pinyin_input(input)) return;
    std::vector<double> spelled;
    std::vector<Candidate *> respaced;
    for (auto &candidate : candidates) {
        if (!candidate.whole) continue;
        if (candidate.respaced)
            respaced.push_back(&candidate);
        else
            spelled.push_back(candidate.score);
    }
    if (spelled.empty() || respaced.empty()) return;
    std::sort(spelled.begin(), spelled.end(), std::greater<>());
    const double first = spelled.front();
    const double third = spelled[std::min(spelled.size(), kSpelledKept) - 1];
    std::stable_sort(respaced.begin(), respaced.end(),
                     [](const Candidate *a, const Candidate *b) { return a->score > b->score; });
    for (size_t i = 0; i < respaced.size(); ++i) {
        double &score = respaced[i]->score;
        const double step = kBehindStep * static_cast<double>(i + 1);
        if (i >= kRespacedAhead)
            score = std::min(score, third - step);
        else if (score >= first)
            score = first - step;
    }
}

void yield_rare_abbreviations(std::vector<Candidate> &candidates, const std::string &input, const Dictionary &dict) {
    if (input.find_first_of("aeiouv") == std::string::npos) return;
    const Candidate *best = nullptr;
    for (const auto &candidate : candidates) {
        if (candidate.source != Source::Correction || !candidate.whole) continue;
        if (!best || candidate.score > best->score) best = &candidate;
    }
    if (!best) return;
    const double ceiling = best->score - kYieldStep;
    const int64_t common = best->weight;
    for (auto &candidate : candidates) {
        if (candidate.source != Source::Jianpin || candidate.score <= ceiling) continue;
        if (candidate.weight * kAbbreviationRarity >= common || learned_word(dict, candidate)) continue;
        candidate.score = ceiling + kYieldedOrder * candidate.score;
    }
}

void mark_umlaut_spellings(std::vector<Candidate> &candidates, const std::string &input, const DecodeOptions &options) {
    if (!options.correction_marker || !(options.correction.transposition || options.correction.neighbor)) return;
    if (input.find("nue") == std::string::npos && input.find("lue") == std::string::npos) return;
    for (auto &candidate : candidates) {
        const bool spelled_with_v =
            candidate.key.find("nve") != std::string::npos || candidate.key.find("lve") != std::string::npos;
        if (candidate.whole && spelled_with_v) candidate.marked = true;
    }
}

} // namespace msime
