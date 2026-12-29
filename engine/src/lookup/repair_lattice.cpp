#include "lookup/repair_lattice.h"

#include "lookup/lattice_words.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <functional>

namespace msime {

namespace {

constexpr int kKeysPerSyllable = 2;
constexpr size_t kWordSyllables = 6;
constexpr size_t kPaths = 3;
constexpr size_t kOffered = 3;
constexpr size_t kChangedChains = 24;
constexpr size_t kPiecesPerSpan = 16;
constexpr size_t kRememberedKeys = 20000;
constexpr double kBlindKeyCost = 2.5;
constexpr double kCostPerSquaredKeyWidth = 0.3;
constexpr double kTouchKeyCost = 0.5;
constexpr double kRestoredLetterCost = 2.5;
constexpr double kDroppedLetterCost = 2.5;
constexpr double kUnsettledTailCost = 1.5;
constexpr double kLargestWordCost = 14.0;
constexpr double kKeyAspect = 1.45;
constexpr double kReachSquared = 3.2;

struct Neighbour {
    char key = 0;
    double cost = 0;
};

const std::vector<Neighbour> &keys_around(char key) {
    static const std::array<std::vector<Neighbour>, 26> around = [] {
        const std::string rows[] = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        const double indent[] = {0.0, 0.5, 1.5};
        struct Centre {
            double x = 0;
            double y = 0;
        };
        std::array<Centre, 26> centres{};
        for (size_t row = 0; row < 3; ++row) {
            for (size_t column = 0; column < rows[row].size(); ++column) {
                centres[static_cast<size_t>(rows[row][column] - 'a')] = {indent[row] + static_cast<double>(column),
                                                                         kKeyAspect * static_cast<double>(row)};
            }
        }
        std::array<std::vector<Neighbour>, 26> out;
        for (size_t a = 0; a < 26; ++a) {
            for (size_t b = 0; b < 26; ++b) {
                const double dx = centres[a].x - centres[b].x;
                const double dy = centres[a].y - centres[b].y;
                const double squared = dx * dx + dy * dy;
                if (a == b || squared > kReachSquared) continue;
                out[a].push_back({static_cast<char>('a' + b),
                                  kBlindKeyCost + kCostPerSquaredKeyWidth * std::max(squared - 1.0, 0.0)});
            }
        }
        return out;
    }();
    static const std::vector<Neighbour> none;
    return key >= 'a' && key <= 'z' ? around[static_cast<size_t>(key - 'a')] : none;
}

struct RepairedSyllable {
    std::string syllable;
    int keys = 0;
    int rewritten = 0;
    double cost = 0;
    int evidence = kAsLikelyAsTyped;
};

struct Typed {
    const std::string &letters;
    const std::vector<KeyLanding> &landings;
};

std::vector<Neighbour> meant_by(const Typed &typed, size_t at, std::array<int, 26> &odds) {
    const KeyLanding &landing = typed.landings[at];
    if (landing.empty()) return keys_around(typed.letters[at]);
    std::vector<Neighbour> out;
    for (size_t i = 0; i < kLandingKeys && landing.near[i]; ++i) {
        if (landing.odds[i] == 0 || landing.near[i] < 'a' || landing.near[i] > 'z') continue;
        odds[static_cast<size_t>(landing.near[i] - 'a')] = landing.odds[i];
        out.push_back(
            {landing.near[i], kTouchKeyCost - std::log10(static_cast<double>(landing.odds[i]) / kAsLikelyAsTyped)});
    }
    return out;
}

void change_keys(const Typed &typed, size_t start, std::string &piece, size_t from, const RepairedSyllable &so_far,
                 std::vector<RepairedSyllable> &out) {
    for (size_t at = from; at < piece.size(); ++at) {
        std::array<int, 26> odds;
        odds.fill(kAsLikelyAsTyped);
        const char original = piece[at];
        for (const Neighbour &meant : meant_by(typed, start + at, odds)) {
            piece[at] = meant.key;
            RepairedSyllable next = so_far;
            next.keys += 1;
            next.cost += meant.cost;
            next.evidence = std::min(next.evidence, odds[static_cast<size_t>(meant.key - 'a')]);
            if (spoken_syllable(piece)) {
                out.push_back(next);
                out.back().syllable = piece;
            }
            if (next.keys < kKeysPerSyllable) change_keys(typed, start, piece, at + 1, next, out);
        }
        piece[at] = original;
    }
}

void restore_letters(const std::string &piece, std::vector<RepairedSyllable> &out) {
    if (piece.size() >= kLongestSyllable) return;
    for (size_t at = 0; at <= piece.size(); ++at) {
        for (char letter = 'a'; letter <= 'z'; ++letter) {
            std::string whole = piece;
            whole.insert(at, 1, letter);
            if (!spoken_syllable(whole)) continue;
            const bool offered = std::any_of(out.begin(), out.end(), [&](const RepairedSyllable &held) {
                return held.rewritten > 0 && held.syllable == whole;
            });
            if (!offered) out.push_back({whole, 0, 1, kRestoredLetterCost});
        }
    }
}

void drop_letters(const std::string &piece, std::vector<RepairedSyllable> &out) {
    if (piece.size() < 2) return;
    for (size_t at = 0; at < piece.size(); ++at) {
        std::string meant = piece;
        meant.erase(at, 1);
        if (meant.size() > 1 && spoken_syllable(meant)) out.push_back({meant, 0, 1, kDroppedLetterCost});
    }
}

std::vector<RepairedSyllable> cheapest(std::vector<RepairedSyllable> pieces) {
    std::stable_sort(pieces.begin(), pieces.end(),
                     [](const RepairedSyllable &a, const RepairedSyllable &b) { return a.cost < b.cost; });
    std::vector<RepairedSyllable> out;
    for (RepairedSyllable &piece : pieces) {
        if (out.size() >= kPiecesPerSpan) break;
        const bool offered = std::any_of(out.begin(), out.end(),
                                         [&](const RepairedSyllable &held) { return held.syllable == piece.syllable; });
        if (!offered) out.push_back(std::move(piece));
    }
    return out;
}

std::vector<RepairedSyllable> pieces_of(const Typed &typed, size_t start, size_t end) {
    std::string piece = typed.letters.substr(start, end - start);
    std::vector<RepairedSyllable> out;
    if (piece.size() <= kLongestSyllable) {
        if (spoken_syllable(piece)) out.push_back({piece});
        change_keys(typed, start, piece, 0, {}, out);
        restore_letters(piece, out);
    }
    drop_letters(piece, out);
    return cheapest(std::move(out));
}

size_t lane_of(int keys, int rewritten) {
    return static_cast<size_t>(keys * (RepairLattice::kRewrittenLetters + 1) + rewritten);
}

template <typename Step> void keep(std::vector<Step> &steps, const Step &step) {
    const auto after =
        std::find_if(steps.begin(), steps.end(), [&](const Step &held) { return held.score < step.score; });
    steps.insert(after, step);
    if (steps.size() > kPaths) steps.pop_back();
}

bool same_landing(const KeyLanding &a, const KeyLanding &b) {
    return a.near == b.near && a.odds == b.odds;
}

} // namespace

std::vector<SlippedReading> RepairLattice::follow(const std::string &letters, const std::vector<KeyLanding> *landings,
                                                  const Dictionary &dict) {
    std::vector<KeyLanding> touched =
        landings && landings->size() == letters.size() ? *landings : std::vector<KeyLanding>(letters.size());
    if (dict_ != &dict || revision_ != dict.contents() || keys_.size() > kRememberedKeys) keys_.clear();
    size_t kept = 0;
    if (dict_ == &dict && revision_ == dict.contents()) {
        const size_t shared = std::min(letters.size(), letters_.size());
        while (kept < shared && letters[kept] == letters_[kept] && same_landing(touched[kept], landings_[kept])) {
            ++kept;
        }
    }
    const bool touched_at_all =
        std::any_of(touched.begin(), touched.end(), [](const KeyLanding &one) { return !one.empty(); });
    const int most_keys = touched_at_all ? kRepairedKeys : kBlindRepairedKeys;
    if (most_keys != most_keys_) kept = 0;
    most_keys_ = most_keys;
    dict_ = &dict;
    revision_ = dict.contents();
    letters_ = letters;
    landings_ = std::move(touched);
    columns_.resize(kept + 1);
    columns_.front().best = {};
    columns_.front().best[0] = {Step{}};
    for (size_t end = kept + 1; end <= letters_.size(); ++end) {
        columns_.emplace_back();
        chain_up(end, dict);
        extend_paths(end, dict);
    }
    return offered();
}

RepairLattice::KnownKey &RepairLattice::known(const std::string &key, const Dictionary &dict) {
    const auto found = keys_.find(key);
    if (found != keys_.end()) return found->second;
    return keys_.emplace(key, KnownKey{dict.has_prefix(key), std::nullopt}).first->second;
}

std::optional<double> RepairLattice::heaviest_word(const std::string &key, const Dictionary &dict) {
    KnownKey &held = known(key, dict);
    if (!held.heaviest) {
        const auto &items = dict.lookup(key);
        held.heaviest = items.empty() ? std::nullopt : std::optional<double>(lattice_word_score(*items.front()));
    }
    return *held.heaviest;
}

void RepairLattice::prune(std::vector<Chain> &chains, const Dictionary &dict) {
    std::vector<std::pair<double, size_t>> words;
    std::vector<std::pair<double, size_t>> prefixes;
    for (size_t index = 0; index < chains.size(); ++index) {
        const Chain &chain = chains[index];
        if (!chain.changed()) continue;
        const auto word = heaviest_word(chain.key, dict);
        if (word) {
            words.emplace_back(*word - chain.cost, index);
        } else {
            prefixes.emplace_back(-chain.cost, index);
        }
    }
    std::vector<bool> dropped(chains.size(), false);
    for (auto *ranked : {&words, &prefixes}) {
        if (ranked->size() <= kChangedChains) continue;
        std::nth_element(ranked->begin(), ranked->begin() + static_cast<std::ptrdiff_t>(kChangedChains), ranked->end(),
                         std::greater<>());
        for (auto at = ranked->begin() + static_cast<std::ptrdiff_t>(kChangedChains); at != ranked->end(); ++at) {
            dropped[at->second] = true;
        }
    }
    size_t held = 0;
    for (size_t index = 0; index < chains.size(); ++index) {
        if (dropped[index]) continue;
        if (held != index) chains[held] = std::move(chains[index]);
        ++held;
    }
    chains.resize(held);
}

void RepairLattice::chain_up(size_t end, const Dictionary &dict) {
    const Typed typed{letters_, landings_};
    Column &column = columns_[end];
    const auto add = [&](Chain chain) {
        if (chain.cost <= kLargestWordCost && known(chain.key, dict).starts) column.chains.push_back(std::move(chain));
    };
    for (size_t length = 1; length <= std::min(kLongestSyllable + 1, end); ++length) {
        const size_t start = end - length;
        for (const RepairedSyllable &piece : pieces_of(typed, start, end)) {
            const std::string syllable = canonical_umlaut(piece.syllable);
            const bool changed = piece.keys + piece.rewritten > 0;
            add({start,
                 syllable,
                 {static_cast<int>(end)},
                 piece.keys,
                 piece.rewritten,
                 piece.cost,
                 changed,
                 piece.evidence});
            for (const Chain &open : columns_[start].chains) {
                if (open.offsets.size() >= kWordSyllables || open.keys + piece.keys > most_keys_ ||
                    open.rewritten + piece.rewritten > kRewrittenLetters ||
                    !known(open.key + "'" + syllable.front(), dict).starts) {
                    continue;
                }
                Chain longer{open.start,
                             open.key + "'" + syllable,
                             open.offsets,
                             open.keys + piece.keys,
                             open.rewritten + piece.rewritten,
                             open.cost + piece.cost,
                             changed,
                             std::min(open.evidence, piece.evidence)};
                longer.offsets.push_back(static_cast<int>(end));
                add(std::move(longer));
            }
        }
    }
    prune(column.chains, dict);
}

void RepairLattice::extend_paths(size_t end, const Dictionary &dict) {
    Column &column = columns_[end];
    for (size_t index = 0; index < column.chains.size(); ++index) {
        const Chain &chain = column.chains[index];
        const Column &before = columns_[chain.start];
        if (std::all_of(before.best.begin(), before.best.end(),
                        [](const std::vector<Step> &held) { return held.empty(); })) {
            continue;
        }
        const auto word = heaviest_word(chain.key, dict);
        if (!word) continue;
        const double score = *word - chain.cost;
        for (int keys = 0; keys + chain.keys <= most_keys_; ++keys) {
            for (int rewritten = 0; rewritten + chain.rewritten <= kRewrittenLetters; ++rewritten) {
                const size_t from = lane_of(keys, rewritten);
                const auto &held = before.best[from];
                for (size_t rank = 0; rank < held.size(); ++rank) {
                    keep(column.best[lane_of(keys + chain.keys, rewritten + chain.rewritten)],
                         Step{held[rank].score + score, from, end, index, rank});
                }
            }
        }
    }
}

SlippedReading RepairLattice::traced(Step step) const {
    SlippedReading reading;
    reading.repaired = true;
    reading.weight = step.score;
    bool last_word = true;
    while (step.end > 0) {
        const Chain &chain = columns_[step.end].chains[step.chain];
        reading.cost += chain.cost;
        reading.evidence = std::min(reading.evidence, chain.evidence);
        if (last_word && chain.changed_last) {
            reading.cost += kUnsettledTailCost;
            reading.weight -= kUnsettledTailCost;
            reading.tail_slipped = true;
        }
        last_word = false;
        const Segments syllables = split_key(chain.key);
        for (size_t i = syllables.size(); i > 0; --i) {
            reading.syllables.push_back(syllables[i - 1]);
            reading.offsets.push_back(chain.offsets[i - 1]);
        }
        step = columns_[chain.start].best[step.lane][step.rank];
    }
    std::reverse(reading.syllables.begin(), reading.syllables.end());
    std::reverse(reading.offsets.begin(), reading.offsets.end());
    for (size_t i = 0; i < reading.syllables.size(); ++i) {
        reading.cut.push_back(
            {reading.syllables[i], LoosePiece::Kind::Syllable, static_cast<size_t>(reading.offsets[i])});
    }
    return reading;
}

std::vector<SlippedReading> RepairLattice::offered() const {
    std::vector<SlippedReading> all;
    for (size_t lane = 1; lane < kLanes; ++lane) {
        for (const Step &step : columns_.back().best[lane]) all.push_back(traced(step));
    }
    std::stable_sort(all.begin(), all.end(),
                     [](const SlippedReading &a, const SlippedReading &b) { return a.weight > b.weight; });
    std::vector<SlippedReading> out;
    for (SlippedReading &reading : all) {
        if (out.size() >= kOffered) break;
        const bool given = std::any_of(out.begin(), out.end(),
                                       [&](const SlippedReading &held) { return held.syllables == reading.syllables; });
        if (!given) out.push_back(std::move(reading));
    }
    return out;
}

} // namespace msime
