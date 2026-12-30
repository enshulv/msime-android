#include "msime/lookup/sentence.h"

#include "msime/lookup/rare_reading.h"
#include "msime/resources/language_model.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <limits>
#include <utility>

namespace msime {

namespace {

constexpr size_t kMaxWordSyllables = 6;
constexpr size_t kHeuristicWords = 2;
constexpr size_t kAlternatives = 4;
constexpr size_t kModelWords = 8;
constexpr size_t kRatedWords = 16;
constexpr size_t kBeam = 8;
constexpr double kAlternativeMargin = 2.0;
constexpr size_t kRatingStates = 2;
constexpr size_t kAlternativeSyllables = 4;
constexpr size_t kOfferedSentences = 3;
constexpr size_t kAlternativeDifference = 2;
constexpr double kAlternativeStep = 0.001;
constexpr double kEvidencePerSyllable = 1.0;
constexpr double kWeightTieBreak = 1e-4;
constexpr double kForeignWordBonus = 0.5;
constexpr double kSyllableBonus = 2.0;
constexpr double kWordCost = 9.0;
constexpr double kSentenceLevel = 7.0;
#ifndef MSIME_SENTENCE_GUARD_MS
#define MSIME_SENTENCE_GUARD_MS 100
#endif
constexpr std::chrono::milliseconds kGuard{MSIME_SENTENCE_GUARD_MS};

struct Path {
    double score = 0;
    std::string text;
    int words = 0;
    LanguageState state;
    std::string key;
};

struct Word {
    std::string text;
    double weight;
    double rare_penalty;
    std::string key;
    bool foreign = false;
};

double weight_score(double weight) {
    return std::log10(std::max(weight, 0.0) + 1.0);
}

double heuristic_score(const Word &word) {
    const double chars = static_cast<double>(utf8_char_count(word.text));
    double score = weight_score(word.weight) + kSyllableBonus * chars - kWordCost;
    score += word.rare_penalty;
    return score;
}

void keep(std::vector<Path> &paths, Path path, size_t limit, bool same_state) {
    for (auto found = paths.begin(); found != paths.end(); ++found) {
        if (found->text != path.text || (same_state && !(found->state == path.state))) continue;
        if (path.score <= found->score) return;
        paths.erase(found);
        break;
    }
    const auto after = std::find_if(paths.begin(), paths.end(), [&](const Path &p) { return p.score < path.score; });
    paths.insert(after, std::move(path));
    if (paths.size() > limit) paths.pop_back();
}

struct Balance {
    double lexical_weight;
    double word_cost;
    double agreement;
};

constexpr Balance kBigramBalance{0.35, 11.0, 0.7};
constexpr Balance kTrigramBalance{0.2, 13.0, 0.7};

struct Rating {
    double language = 0;
    double lexical = 0;
};

bool near_homograph(const std::string &first, const std::string &second) {
    const std::u32string a = utf8_to_utf32(first);
    const std::u32string b = utf8_to_utf32(second);
    if (a.size() != b.size()) return false;
    size_t different = 0;
    for (size_t i = 0; i < a.size(); ++i) different += a[i] != b[i];
    return different > 0 && different <= kAlternativeDifference;
}

class Lattice {
  public:
    explicit Lattice(size_t length) : spans_(length * kMaxWordSyllables) {}

    std::vector<Word> &at(size_t first, size_t count) { return spans_[first * kMaxWordSyllables + count - 1]; }
    const std::vector<Word> &at(size_t first, size_t count) const {
        return spans_[first * kMaxWordSyllables + count - 1];
    }

    std::vector<Word> leading(size_t first, size_t count, size_t limit) const {
        std::vector<Word> out;
        size_t taken = 0;
        for (const Word &word : at(first, count)) {
            if (!word.foreign && taken++ >= limit) continue;
            out.push_back(word);
        }
        return out;
    }

  private:
    std::vector<std::vector<Word>> spans_;
};

struct Sentence {
    Candidate row;
    double score = 0;
    int words = 0;
    size_t syllables = 0;
};

} // namespace

struct SentenceSearch::Impl {
    const Dictionary &dict;
    bool show_next;
    double bonus;
    bool badge;
    size_t alternatives;
    const LanguageModel *model;
    SentenceClock clock;
    std::function<bool(const std::string &, size_t)> accepts;
    std::chrono::steady_clock::time_point deadline;
    size_t work_left;
    bool expired = false;
    std::vector<std::vector<Sentence>> heuristic;
    std::vector<Sentence> modelled;
    size_t fewest_syllables = std::numeric_limits<size_t>::max();

    Impl(const Dictionary &d, const DecodeOptions &options)
        : dict(d), show_next(options.sentence_show_next), bonus(options.sentence_bonus), badge(options.sentence_badge),
          alternatives(options.sentence_alternatives),
          model(options.model && options.model->loaded() ? options.model : nullptr), clock(options.clock),
          accepts(options.accepts), work_left(options.sentence_work_limit) {
        if (model) deadline = clock() + kGuard;
    }

    template <typename Spans, typename Extend>
    std::vector<Path> walk(size_t length, const Path &start, Spans spans, Extend extend) {
        std::vector<std::vector<Path>> paths(length + 1);
        paths[0].push_back(start);
        for (size_t i = 0; i < length; ++i) {
            if (paths[i].empty()) continue;
            for (size_t count = 1; count <= kMaxWordSyllables && i + count <= length; ++count) {
                for (const Word &word : spans(i, count)) extend(paths[i], paths[i + count], word);
                if (expired) return {};
            }
        }
        return paths[length];
    }

    static std::string cells_of(const Segments &syllables, const SentenceWord &word) {
        const auto first = syllables.begin() + static_cast<std::ptrdiff_t>(word.start);
        return join_key(Segments(first, first + static_cast<std::ptrdiff_t>(word.cells)));
    }

    std::vector<Word> words_of(const Segments &syllables, size_t first, size_t count, size_t word_limit) const {
        Segments span;
        for (size_t i = first; i < first + count; ++i) span.push_back(canonical_umlaut(syllables[i]));
        const std::string key = join_key(span);
        std::vector<Word> out;
        size_t taken = 0;
        std::vector<const WordItem *> dict_items = dict.lookup(key);
        std::stable_sort(dict_items.begin(), dict_items.end(), [](const WordItem *a, const WordItem *b) {
            return a->sentence_weight() > b->sentence_weight();
        });
        for (size_t k = 0; k < dict_items.size() && taken < word_limit; ++k) {
            const auto &item = *dict_items[k];
            if (accepts && !accepts(item.value, first)) continue;
            const double rare =
                rare_reading_penalty(utf8_char_count(item.value), item.sentence_weight(), dict.syllable_weight(key));
            out.push_back({item.value, item.sentence_weight(), rare, key});
            ++taken;
        }
        return out;
    }

    template <typename Spans> std::vector<Path> model_walk(size_t length, Spans spans) {
        Path start;
        start.state = model->sentence_start();
        size_t limit = std::max(kBeam, alternatives);
        const auto extend = [&](const std::vector<Path> &from, std::vector<Path> &to, const Word &word) {
            if (out_of_time()) return;
            const double bias = bias_of(word);
            const size_t extended = std::min(from.size(), std::max<size_t>(work_left, 1));
            work_left -= std::min(work_left, extended);
            for (size_t i = 0; i < extended; ++i) {
                const Path &path = from[i];
                Path next{0,
                          path.text + word.text,
                          path.words + 1,
                          {},
                          path.key.empty() ? word.key : path.key + "'" + word.key};
                next.score = path.score + advance(path.state, word, next.state) + bias;
                keep(to, std::move(next), limit, true);
            }
        };
        return offered(
            limit,
            [&](size_t held) {
                limit = held;
                return walk(length, start, spans, extend);
            },
            [&](const Path &path) { return dict.withdrawn(path.key, path.text); });
    }

    std::vector<Word> spanned(const SpanWords &words, size_t first, size_t count) const {
        std::vector<Word> out;
        for (auto &word : words(first, count)) {
            const double rare =
                rare_reading_penalty(utf8_char_count(word.text), word.weight, dict.syllable_weight(word.key));
            out.push_back({std::move(word.text), word.weight, rare, std::move(word.key)});
        }
        return out;
    }

    std::optional<LikelySentence> heaviest(size_t length, const SpanWords &words) {
        const auto paths = walk(
            length, Path{}, [&](size_t first, size_t count) { return spanned(words, first, count); },
            [](const std::vector<Path> &from, std::vector<Path> &to, const Word &word) {
                const double score = heuristic_score(word);
                for (const auto &path : from) {
                    Path next{path.score + score,
                              path.text + word.text,
                              path.words + 1,
                              {},
                              path.key.empty() ? word.key : path.key + "'" + word.key};
                    keep(to, std::move(next), 1, false);
                }
            });
        if (paths.empty()) return std::nullopt;
        return LikelySentence{paths.front().text, paths.front().key, paths.front().score};
    }

    std::optional<LikelySentence> worded_by_model(size_t length, const SpanWords &words) {
        const auto weighed = heaviest(length, words);
        if (!weighed) return std::nullopt;
        Lattice lattice(length);
        for (size_t first = 0; first < length; ++first) {
            for (size_t count = 1; count <= kMaxWordSyllables && first + count <= length; ++count)
                lattice.at(first, count) = spanned(words, first, count);
        }
        std::vector<Path> scored =
            model_walk(length, [&](size_t first, size_t count) { return lattice.at(first, count); });
        if (expired || scored.empty()) return std::nullopt;
        weigh(scored, {Path{weighed->score, weighed->text, 0, {}, weighed->key}}, length, lattice);
        const auto top = std::max_element(scored.begin(), scored.end(),
                                          [](const Path &a, const Path &b) { return a.score < b.score; });
        double score = weighed->score;
        if (!weak_model()) {
            const double language = rate(top->text, length, lattice).language;
            if (std::isfinite(language)) score += language + kEvidencePerSyllable * static_cast<double>(length);
        }
        return LikelySentence{top->text, top->key, score};
    }

    bool out_of_time() {
        if (!expired && clock() > deadline) {
            expired = true;
            model->report_guard();
        }
        return expired;
    }

    template <typename Walk, typename Deleted>
    static std::vector<Path> offered(size_t limit, const Walk &walk_holding, const Deleted &deleted) {
        for (size_t held = limit;;) {
            std::vector<Path> paths = walk_holding(held);
            const size_t found = paths.size();
            paths.erase(std::remove_if(paths.begin(), paths.end(), deleted), paths.end());
            const size_t removed = found - paths.size();
            if (removed == 0 || paths.size() >= limit || found < held) {
                if (paths.size() > limit) paths.resize(limit);
                return paths;
            }
            held += removed;
        }
    }

    std::optional<LikelySentence> best(const std::vector<Path> &paths) const {
        if (expired || paths.empty()) return std::nullopt;
        return LikelySentence{paths.front().text, paths.front().key, paths.front().score};
    }

    double advance(const LanguageState &state, const Word &whole, LanguageState &next) const {
        const std::string &word = whole.text;
        const std::u32string chars = utf8_to_utf32(word);
        if (chars.size() < 2 || whole.foreign || model->knows(word)) return model->advance(state, word, next);
        LanguageState current = state;
        double score = 0;
        for (const char32_t ch : chars) {
            score += model->advance(current, utf32_to_utf8(std::u32string(1, ch)), next);
            current = next;
        }
        return score;
    }

    Rating rate(const std::string &text, size_t syllables, const Lattice &lattice) const {
        const std::u32string chars = utf8_to_utf32(text);
        const double unreachable = -std::numeric_limits<double>::infinity();
        const Rating unrated{unreachable, -balance().word_cost * static_cast<double>(chars.size())};
        if (chars.size() != syllables) return unrated;
        std::vector<std::vector<Path>> paths(syllables + 1);
        std::vector<double> lexical(syllables + 1, unreachable);
        Path start;
        start.state = model->sentence_start();
        paths[0].push_back(start);
        lexical[0] = 0;
        for (size_t i = 0; i < syllables; ++i) {
            if (paths[i].empty()) continue;
            for (size_t count = 1; count <= kMaxWordSyllables && i + count <= syllables; ++count) {
                const std::string part = utf32_to_utf8(chars.substr(i, count));
                const std::vector<Word> &words = lattice.at(i, count);
                const auto word = std::find_if(words.begin(), words.end(),
                                               [&](const Word &candidate) { return candidate.text == part; });
                if (word == words.end()) continue;
                lexical[i + count] = std::max(lexical[i + count], lexical[i] + weight_score(word->weight) +
                                                                      word->rare_penalty - balance().word_cost);
                for (const Path &path : paths[i]) {
                    Path next{0, path.text + part, 0, {}, {}};
                    next.score = path.score + advance(path.state, *word, next.state) + bias_of(*word);
                    keep(paths[i + count], std::move(next), kRatingStates, true);
                }
            }
        }
        if (paths.back().empty()) return unrated;
        return {paths.back().front().score, lexical.back()};
    }

    bool weak_model() const { return model->order() < 3; }

    const Balance &balance() const { return weak_model() ? kBigramBalance : kTrigramBalance; }

    double bias_of(const Word &word) const {
        double bias = kWeightTieBreak * weight_score(word.weight) + word.rare_penalty;
        if (word.foreign && !model->knows(word.text)) bias += kForeignWordBonus;
        return bias;
    }

    void weigh(std::vector<Path> &scored, const std::vector<Path> &plain, size_t syllables,
               const Lattice &lattice) const {
        const std::string unmodelled = plain.front().text;
        for (const Path &path : plain) {
            const bool walked =
                std::any_of(scored.begin(), scored.end(), [&](const Path &other) { return other.text == path.text; });
            if (walked) continue;
            Path added{-std::numeric_limits<double>::infinity(), path.text, path.words, {}, path.key};
            scored.push_back(std::move(added));
        }
        for (Path &path : scored) {
            const Rating rating = rate(path.text, syllables, lattice);
            path.score = std::max(path.score, rating.language) + balance().lexical_weight * rating.lexical;
            if (path.text == unmodelled) path.score += balance().agreement;
        }
    }

    std::vector<Sentence> sentences(const std::vector<Path> &paths, const std::string &key, double rank,
                                    int raw_length) const {
        std::vector<Sentence> out;
        out.reserve(paths.size());
        for (const auto &path : paths) {
            Candidate row;
            row.text = path.text;
            row.key = key;
            row.source = Source::Sentence;
            row.score = rank;
            row.consumed_raw = raw_length;
            row.weight = static_cast<int32_t>((rank - bonus - kSentenceLevel) * 1000);
            out.push_back({std::move(row), path.score, path.words, split_key(key).size()});
        }
        return out;
    }

    void add(const Segments &syllables, int raw_length, const std::vector<SentenceWord> &extra) {
        const std::string key = join_key(syllables);
        const size_t words = alternatives ? kModelWords : kHeuristicWords;
        const size_t kept = std::max(show_next ? kAlternatives : 1, alternatives);
        Lattice lattice(syllables.size());
        for (size_t first = 0; first < syllables.size(); ++first) {
            for (size_t count = 1; count <= kMaxWordSyllables && first + count <= syllables.size(); ++count) {
                std::vector<Word> &span = lattice.at(first, count);
                span = words_of(syllables, first, count, model ? kRatedWords : words);
                for (const auto &word : extra) {
                    if (word.start != first || word.cells != count) continue;
                    span.push_back({word.text, static_cast<double>(word.weight), 0, cells_of(syllables, word), true});
                }
            }
        }
        const auto plain = offered(
            kept,
            [&](size_t held) {
                return walk(
                    syllables.size(), Path{},
                    [&](size_t first, size_t count) { return lattice.leading(first, count, words); },
                    [&](const std::vector<Path> &from, std::vector<Path> &to, const Word &word) {
                        const double score = heuristic_score(word);
                        for (const auto &path : from) {
                            keep(to, {path.score + score, path.text + word.text, path.words + 1, {}, {}}, held, false);
                        }
                    });
            },
            [&](const Path &path) { return dict.withdrawn(key, path.text); });
        if (plain.empty()) return;
        const double rank = plain.front().score + kSentenceLevel + bonus;
        heuristic.push_back(sentences(plain, key, rank, raw_length));

        if (!model || expired) return;
        auto scored = model_walk(
            syllables.size(), [&](size_t first, size_t count) { return lattice.leading(first, count, kModelWords); });
        if (extra.empty() && !scored.empty()) weigh(scored, plain, syllables.size(), lattice);
        for (auto &sentence : sentences(scored, key, rank, raw_length)) modelled.push_back(std::move(sentence));
    }

    const Sentence *choose(const std::vector<Sentence> &ordered,
                           const std::function<bool(const std::string &)> &listed) const {
        for (const auto &sentence : ordered) {
            if (!show_next) return sentence.words < 2 ? nullptr : &sentence;
            if (sentence.words >= 2 && !listed(sentence.row.text)) return &sentence;
        }
        return nullptr;
    }

    std::vector<Sentence> best_first() const {
        std::vector<Sentence> ordered;
        if (!model || expired) {
            for (const auto &segmentation : heuristic)
                ordered.insert(ordered.end(), segmentation.begin(), segmentation.end());
        } else {
            ordered = modelled;
        }
        std::stable_sort(ordered.begin(), ordered.end(),
                         [](const Sentence &a, const Sentence &b) { return a.score > b.score; });
        return ordered;
    }

    std::vector<RankedSentence> ranked(size_t limit) const {
        std::vector<RankedSentence> out;
        for (const auto &sentence : best_first()) {
            if (out.size() == limit) break;
            const bool listed = std::any_of(out.begin(), out.end(),
                                            [&](const RankedSentence &kept) { return kept.text == sentence.row.text; });
            if (sentence.words < 2 || listed) continue;
            out.push_back({sentence.row.text, sentence.row.key});
        }
        return out;
    }

    void offer_alternatives(const std::vector<Sentence> &ordered, const Sentence &best,
                            const std::function<bool(const std::string &)> &listed,
                            std::vector<Candidate> &rows) const {
        if (best.syllables < kAlternativeSyllables) return;
        for (const auto &sentence : ordered) {
            if (rows.size() >= kOfferedSentences || sentence.score < best.score - kAlternativeMargin) return;
            if (sentence.words < 2 || sentence.row.key != best.row.key || listed(sentence.row.text) ||
                !near_homograph(best.row.text, sentence.row.text))
                continue;
            const bool offered_already = std::any_of(
                rows.begin(), rows.end(), [&](const Candidate &row) { return row.text == sentence.row.text; });
            if (offered_already) continue;
            rows.push_back(sentence.row);
            rows.back().score = best.row.score - kAlternativeStep * static_cast<double>(rows.size() - 1);
            if (badge) rows.back().annotation = kSentenceBadge;
        }
    }

    std::vector<Candidate> settle(const std::function<bool(const std::string &)> &listed) const {
        std::vector<Candidate> rows;
        auto emit = [&](const Sentence *sentence) {
            if (!sentence) return;
            rows.push_back(sentence->row);
            if (badge) rows.back().annotation = kSentenceBadge;
        };
        if (show_next && (!model || expired)) {
            for (const auto &ordered : heuristic) emit(choose(ordered, listed));
            return rows;
        }
        std::vector<Sentence> ordered = best_first();
        if (!model || expired) {
            ordered.erase(std::remove_if(ordered.begin(), ordered.end(),
                                         [&](const Sentence &s) { return s.syllables > fewest_syllables; }),
                          ordered.end());
        }
        const Sentence *best = choose(ordered, listed);
        if (!best || listed(best->row.text)) return rows;
        emit(best);
        if (model && !expired) offer_alternatives(ordered, *best, listed, rows);
        return rows;
    }
};

SentenceSearch::SentenceSearch(const Dictionary &dict, const DecodeOptions &options)
    : impl_(std::make_unique<Impl>(dict, options)) {}

SentenceSearch::~SentenceSearch() = default;

void SentenceSearch::add(const Segments &syllables, int raw_length, const std::vector<SentenceWord> &extra) {
    impl_->fewest_syllables = std::min(impl_->fewest_syllables, syllables.size());
    if (syllables.size() >= 2) impl_->add(syllables, raw_length, extra);
}

std::optional<LikelySentence> SentenceSearch::most_likely(const Segments &syllables) {
    if (!impl_->model || impl_->expired) return std::nullopt;
    return impl_->best(impl_->model_walk(syllables.size(), [&](size_t first, size_t count) {
        return impl_->words_of(syllables, first, count, kModelWords);
    }));
}

std::optional<LikelySentence> SentenceSearch::most_likely(size_t length, const SpanWords &words) {
    if (!impl_->model || impl_->expired) return std::nullopt;
    return impl_->best(impl_->model_walk(length, [&](size_t first, size_t count) {
        std::vector<Word> out;
        for (auto &word : words(first, count))
            out.push_back({std::move(word.text), word.weight, 0, std::move(word.key)});
        return out;
    }));
}

std::optional<LikelySentence> SentenceSearch::compose(size_t length, const SpanWords &words) {
    if (impl_->model && !impl_->expired) {
        auto found = impl_->worded_by_model(length, words);
        if (found) return found;
    }
    const bool expired = std::exchange(impl_->expired, false);
    auto found = impl_->heaviest(length, words);
    impl_->expired = expired;
    return found;
}

bool SentenceSearch::timed_out() const {
    return impl_->expired;
}

std::vector<Candidate> SentenceSearch::settle(const std::function<bool(const std::string &)> &listed) const {
    return impl_->settle(listed);
}

std::vector<RankedSentence> SentenceSearch::ranked(size_t limit) const {
    return impl_->ranked(limit);
}

} // namespace msime
