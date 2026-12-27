#include "msime/lookup/sentence.h"

#include "msime/lookup/rare_reading.h"
#include "msime/resources/language_model.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>

namespace msime {

namespace {

constexpr size_t kMaxWordSyllables = 6;
constexpr size_t kHeuristicWords = 2;
constexpr size_t kAlternatives = 4;
constexpr size_t kModelWords = 8;
constexpr size_t kModelUserWords = 4;
constexpr size_t kBeam = 8;
constexpr double kWeightTieBreak = 1e-4;
constexpr double kUserWordBonus = 0.5;
constexpr double kForeignWordBonus = 0.5;
constexpr double kSyllableBonus = 2.0;
constexpr double kWordCost = 9.0;
constexpr double kSentenceLevel = 7.0;
constexpr std::chrono::milliseconds kGuard{100};
constexpr const char *kBadge = "〔Trigram〕";

struct Path {
    double score = 0;
    std::string text;
    int words = 0;
    LanguageState state;
    std::string key;
    size_t singles = 0;
};

struct Word {
    std::string text;
    double weight;
    bool user;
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
    if (word.user) score += 1.5;
    score += word.rare_penalty;
    return score;
}

void keep(std::vector<Path> &paths, Path path, size_t limit, bool same_state) {
    for (auto found = paths.begin(); found != paths.end(); ++found) {
        if (found->text != path.text || found->singles != path.singles ||
            (same_state && !(found->state == path.state))) {
            continue;
        }
        if (path.score <= found->score) return;
        paths.erase(found);
        break;
    }
    const auto after = std::find_if(paths.begin(), paths.end(), [&](const Path &p) { return p.score < path.score; });
    paths.insert(after, std::move(path));
    if (paths.size() > limit) paths.pop_back();
}

std::string joined_key(const std::string &head, const std::string &tail) {
    return head.empty() ? tail : head + "'" + tail;
}

std::string canonical_syllables(const Segments &syllables, size_t first) {
    Segments tail;
    for (size_t i = first; i < syllables.size(); ++i) tail.push_back(canonical_umlaut(syllables[i]));
    return join_key(tail);
}

struct Sentence {
    Candidate row;
    double score = 0;
    int words = 0;
};

} // namespace

struct SentenceSearch::Impl {
    const Dictionary &dict;
    const UserDictionary &user;
    bool show_next;
    double bonus;
    bool badge;
    size_t alternatives;
    const LanguageModel *model;
    SentenceClock clock;
    std::function<bool(const std::string &, size_t)> accepts;
    std::chrono::steady_clock::time_point deadline;
    size_t work_left;
    bool withdraws;
    bool expired = false;
    std::vector<std::vector<Sentence>> heuristic;
    std::vector<Sentence> modelled;

    Impl(const Dictionary &d, const UserDictionary &u, const DecodeOptions &options)
        : dict(d), user(u), show_next(options.sentence_show_next), bonus(options.sentence_bonus),
          badge(options.sentence_badge), alternatives(options.sentence_alternatives),
          model(options.model && options.model->loaded() ? options.model : nullptr), clock(options.clock),
          accepts(options.accepts), work_left(options.sentence_work_limit), withdraws(d.withdraws_words()) {
        if (model) deadline = clock() + kGuard;
    }

    bool extends(const Path &from, const Word &word, Path &next) const {
        if (!withdraws) return true;
        next.key = joined_key(from.key, word.key);
        next.singles = utf8_char_count(word.text) == 1 ? from.singles + 1 : 0;
        return next.singles < 2 || !spells_withdrawn(next);
    }

    bool spells_withdrawn(const Path &path) const {
        const std::u32string characters = utf8_to_utf32(path.text);
        const Segments syllables = split_key(path.key);
        for (size_t count = 2; count <= path.singles && count <= syllables.size(); ++count) {
            const std::string text = utf32_to_utf8(characters.substr(characters.size() - count));
            if (dict.withdrawn(canonical_syllables(syllables, syllables.size() - count), text)) return true;
        }
        return false;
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

    std::vector<Word> words_of(const Segments &syllables, size_t first, size_t count, size_t word_limit,
                               size_t user_limit) const {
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
            out.push_back({item.value, item.sentence_weight(), false, rare, key});
            ++taken;
        }
        taken = 0;
        const auto &user_items = user.lookup(key);
        for (size_t k = 0; k < user_items.size() && taken < user_limit; ++k) {
            if (accepts && !accepts(user_items[k]->value, first)) continue;
            const UserWord &own = *user_items[k];
            if (own.sentence.pinned() && own.origin == learning::Origin::Learned) continue;
            out.push_back(
                {own.value,
                 static_cast<double>(own.sentence.pinned() ? own.sentence.weight_before_pin() : own.weight) * 8.0, true,
                 0, key});
            ++taken;
        }
        return out;
    }

    template <typename Spans> std::vector<Path> model_walk(size_t length, Spans spans) {
        Path start;
        start.state = model->sentence_start();
        return walk(length, start, spans, [&](const std::vector<Path> &from, std::vector<Path> &to, const Word &word) {
            if (out_of_time()) return;
            double bias = kWeightTieBreak * weight_score(word.weight) + word.rare_penalty;
            if (word.user) bias += kUserWordBonus;
            if (word.foreign && !model->knows(word.text)) bias += kForeignWordBonus;
            const size_t extended = std::min(from.size(), std::max<size_t>(work_left, 1));
            work_left -= std::min(work_left, extended);
            for (size_t i = 0; i < extended; ++i) {
                const Path &path = from[i];
                Path next{0, path.text + word.text, path.words + 1, {}, joined_key(path.key, word.key)};
                if (!extends(path, word, next)) continue;
                next.score = path.score + advance(path.state, word, next.state) + bias;
                keep(to, std::move(next), std::max(kBeam, alternatives), true);
            }
        });
    }

    static void keep_distinct(std::vector<Path> &paths, size_t limit) {
        std::vector<Path> distinct;
        for (auto &path : paths) {
            const bool listed =
                std::any_of(distinct.begin(), distinct.end(), [&](const Path &held) { return held.text == path.text; });
            if (!listed && distinct.size() < limit) distinct.push_back(std::move(path));
        }
        paths = std::move(distinct);
    }

    bool out_of_time() {
        if (!expired && clock() > deadline) {
            expired = true;
            model->report_guard();
        }
        return expired;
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
            out.push_back({std::move(row), path.score, path.words});
        }
        return out;
    }

    void add(const Segments &syllables, int raw_length, const std::vector<SentenceWord> &extra) {
        const std::string key = join_key(syllables);
        const size_t words = alternatives ? kModelWords : kHeuristicWords;
        const size_t kept = std::max(show_next ? kAlternatives : 1, alternatives);
        const auto words_at = [&](size_t first, size_t count, size_t word_limit, size_t user_limit) {
            std::vector<Word> out = words_of(syllables, first, count, word_limit, user_limit);
            for (const auto &word : extra) {
                if (word.start != first || word.cells != count) continue;
                out.push_back({word.text, static_cast<double>(word.weight), false, 0, cells_of(syllables, word), true});
            }
            return out;
        };
        const size_t held = withdraws ? std::max(kBeam, kept) : kept;
        auto plain = walk(
            syllables.size(), Path{},
            [&](size_t first, size_t count) { return words_at(first, count, words, kHeuristicWords); },
            [&](const std::vector<Path> &from, std::vector<Path> &to, const Word &word) {
                const double score = heuristic_score(word);
                for (const auto &path : from) {
                    Path next{path.score + score, path.text + word.text, path.words + 1, {}, {}};
                    if (extends(path, word, next)) keep(to, std::move(next), held, false);
                }
            });
        if (plain.empty()) return;
        if (withdraws) keep_distinct(plain, kept);
        const double rank = plain.front().score + kSentenceLevel + bonus;
        heuristic.push_back(sentences(plain, key, rank, raw_length));

        if (!model || expired) return;
        const auto scored = model_walk(syllables.size(), [&](size_t first, size_t count) {
            return words_at(first, count, kModelWords, kModelUserWords);
        });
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

    std::vector<Candidate> settle(const std::function<bool(const std::string &)> &listed) const {
        std::vector<Candidate> rows;
        auto emit = [&](const Sentence *sentence) {
            if (!sentence) return;
            rows.push_back(sentence->row);
            if (badge) rows.back().annotation = kBadge;
        };
        if (!model || expired) {
            for (const auto &ordered : heuristic) emit(choose(ordered, listed));
            return rows;
        }
        const std::vector<Sentence> ordered = best_first();
        const Sentence *best = choose(ordered, listed);
        if (best && !listed(best->row.text)) emit(best);
        return rows;
    }
};

SentenceSearch::SentenceSearch(const Dictionary &dict, const UserDictionary &user, const DecodeOptions &options)
    : impl_(std::make_unique<Impl>(dict, user, options)) {}

SentenceSearch::~SentenceSearch() = default;

void SentenceSearch::add(const Segments &syllables, int raw_length, const std::vector<SentenceWord> &extra) {
    if (syllables.size() >= 2) impl_->add(syllables, raw_length, extra);
}

std::optional<LikelySentence> SentenceSearch::most_likely(const Segments &syllables) {
    if (!impl_->model || impl_->expired) return std::nullopt;
    return impl_->best(impl_->model_walk(syllables.size(), [&](size_t first, size_t count) {
        return impl_->words_of(syllables, first, count, kModelWords, kModelUserWords);
    }));
}

std::optional<LikelySentence> SentenceSearch::most_likely(size_t length, const SpanWords &words) {
    if (!impl_->model || impl_->expired) return std::nullopt;
    return impl_->best(impl_->model_walk(length, [&](size_t first, size_t count) {
        std::vector<Word> out;
        for (auto &word : words(first, count))
            out.push_back({std::move(word.text), word.weight, word.user, 0, std::move(word.key)});
        return out;
    }));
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
