#include "lookup/slip_lattice.h"

#include "msime/lookup/autocorrect.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <functional>

namespace msime {

namespace {

constexpr size_t kLongestSyllable = 6;
constexpr int kLongestWord = 6;
constexpr size_t kPaths = 3;
constexpr double kSyllableBonus = 2.0;
constexpr double kWordCost = 9.0;
constexpr double kBlindSlipCost = 2.5;
constexpr double kUnsettledTailCost = 1.5;
constexpr uint8_t kLeastOdds = 1;
constexpr double kTouchSlipCost = 0.5;
constexpr int kSlipsPerSyllable = 2;
constexpr int kSlipsPerWord = 3;
constexpr double kLargestWordCost = 6.0;
constexpr double kBrushedKeyCost = 1.5;
constexpr double kSwappedPairCost = 2.5;
constexpr size_t kOfferedEdits = 4;
constexpr size_t kEditedChains = 32;

const std::string &keys_beside(char key) {
    static const std::array<std::string, 26> beside = [] {
        std::array<std::string, 26> out;
        for (char a = 'a'; a <= 'z'; ++a) {
            for (char b = 'a'; b <= 'z'; ++b) {
                if (adjacent_keys(a, b)) out[static_cast<size_t>(a - 'a')].push_back(b);
            }
        }
        return out;
    }();
    static const std::string none;
    return key >= 'a' && key <= 'z' ? beside[static_cast<size_t>(key - 'a')] : none;
}

bool spoken(const std::string &piece) {
    return piece.find_first_of("aeiouv") != std::string::npos && is_complete_syllable(piece);
}

struct SyllableKey {
    size_t start = 0;
    std::string syllable;
    int slips = 0;
    double cost = 0;
    int evidence = kAsLikelyAsTyped;
    int edits = 0;
};

bool brushed(const std::string &letters, size_t at) {
    const auto near = [&](size_t other) {
        return letters[other] == letters[at] || adjacent_keys(letters[other], letters[at]);
    };
    return (at > 0 && near(at - 1)) || (at + 1 < letters.size() && near(at + 1));
}

void offer_edit(std::vector<SyllableKey> &out, size_t start, const std::string &piece, double cost) {
    if (piece.size() < 2 || !spoken(piece)) return;
    for (SyllableKey &held : out) {
        if (held.start != start || held.syllable != piece) continue;
        if (held.edits > 0 && cost < held.cost) held.cost = cost;
        return;
    }
    out.push_back({start, piece, 0, cost, kAsLikelyAsTyped, 1});
}

void edited_syllables(const std::string &letters, size_t end, std::vector<SyllableKey> &out) {
    for (size_t length = 1; length <= std::min(kLongestSyllable + 1, end); ++length) {
        const size_t start = end - length;
        const std::string typed = letters.substr(start, length);
        if (length <= kLongestSyllable) {
            for (size_t at = 0; at + 1 < length; ++at) {
                std::string piece = typed;
                std::swap(piece[at], piece[at + 1]);
                offer_edit(out, start, piece, kSwappedPairCost);
            }
        }
        for (size_t at = 0; at < length; ++at) {
            if (!brushed(letters, start + at)) continue;
            std::string piece = typed;
            piece.erase(at, 1);
            offer_edit(out, start, piece, kBrushedKeyCost);
        }
    }
}

void touched_slips(const std::vector<KeyLanding> &landings, size_t start, std::string &piece, size_t from,
                   const SyllableKey &so_far, std::vector<SyllableKey> &out) {
    for (size_t at = from; at < piece.size(); ++at) {
        const KeyLanding &landing = landings[start + at];
        const char typed = piece[at];
        for (size_t i = 0; i < kLandingKeys && landing.near[i]; ++i) {
            if (landing.odds[i] < kLeastOdds) continue;
            piece[at] = landing.near[i];
            SyllableKey next = so_far;
            next.slips += 1;
            next.cost += kTouchSlipCost - std::log10(static_cast<double>(landing.odds[i]) / kAsLikelyAsTyped);
            next.evidence = std::min(next.evidence, static_cast<int>(landing.odds[i]));
            if (spoken(piece)) {
                out.push_back(next);
                out.back().syllable = piece;
            }
            if (next.slips < kSlipsPerSyllable) touched_slips(landings, start, piece, at + 1, next, out);
        }
        piece[at] = typed;
    }
}

void blind_slips(size_t start, std::string &piece, std::vector<SyllableKey> &out) {
    for (size_t at = 0; at < piece.size(); ++at) {
        const char typed = piece[at];
        for (const char meant : keys_beside(typed)) {
            piece[at] = meant;
            if (spoken(piece)) out.push_back({start, piece, 1, kBlindSlipCost, 0});
        }
        piece[at] = typed;
    }
}

std::vector<SyllableKey> syllables_ending_at(const std::string &letters, size_t end,
                                             const std::vector<KeyLanding> &landings, bool touched) {
    std::vector<SyllableKey> out;
    for (size_t length = 1; length <= std::min(kLongestSyllable, end); ++length) {
        const size_t start = end - length;
        std::string piece = letters.substr(start, length);
        if (spoken(piece)) out.push_back({start, piece});
        if (touched) {
            touched_slips(landings, start, piece, 0, {start, {}}, out);
        } else {
            blind_slips(start, piece, out);
        }
    }
    edited_syllables(letters, end, out);
    return out;
}

double word_score(const WordItem &item) {
    return std::log10(std::max(item.sentence_weight(), 0.0) + 1.0) +
           kSyllableBonus * static_cast<double>(utf8_char_count(item.value)) - kWordCost;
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

void SlipLattice::follow(const std::string &letters, const std::vector<KeyLanding> *landings, const Dictionary &dict) {
    std::vector<KeyLanding> touched =
        landings && landings->size() == letters.size() ? *landings : std::vector<KeyLanding>(letters.size());
    const bool by_touch =
        std::any_of(touched.begin(), touched.end(), [](const KeyLanding &one) { return !one.empty(); });
    size_t kept = 0;
    if (dict_ == &dict && revision_ == dict.revision() && by_touch == by_touch_) {
        const size_t shared = std::min(letters.size(), letters_.size());
        while (kept < shared && letters[kept] == letters_[kept] && same_landing(touched[kept], landings_[kept])) ++kept;
    }
    dict_ = &dict;
    revision_ = dict.revision();
    letters_ = letters;
    by_touch_ = by_touch;
    landings_ = std::move(touched);
    columns_.resize(kept + 1);
    columns_.front().best = {};
    columns_.front().best[0] = {Step{}};
    for (size_t end = kept + 1; end <= letters_.size(); ++end) {
        columns_.emplace_back();
        extend(end, dict);
    }
}

void SlipLattice::extend(size_t end, const Dictionary &dict) {
    Column &column = columns_[end];
    const int most = by_touch_ ? kSlipsPerWord : 1;
    const auto add = [&](Chain chain) {
        if (chain.cost <= kLargestWordCost && dict.has_prefix(chain.key)) column.chains.push_back(std::move(chain));
    };
    for (const SyllableKey &piece : syllables_ending_at(letters_, end, landings_, by_touch_)) {
        const std::string syllable = canonical_umlaut(piece.syllable);
        add({piece.start,
             syllable,
             {static_cast<int>(end)},
             piece.slips,
             piece.cost,
             piece.slips + piece.edits > 0,
             piece.evidence,
             piece.edits});
        for (const Chain &open : columns_[piece.start].chains) {
            if (piece.edits + open.edits > 0 && piece.slips + open.slips > 0) continue;
            if (static_cast<int>(open.offsets.size()) >= kLongestWord || open.slips + piece.slips > most ||
                open.edits + piece.edits > 1) {
                continue;
            }
            Chain longer{open.start,
                         open.key + "'" + syllable,
                         open.offsets,
                         open.slips + piece.slips,
                         open.cost + piece.cost,
                         piece.slips + piece.edits > 0,
                         std::min(open.evidence, piece.evidence),
                         open.edits + piece.edits};
            longer.offsets.push_back(static_cast<int>(end));
            add(std::move(longer));
        }
    }
    std::vector<std::pair<double, size_t>> edited_chains;
    for (size_t index = 0; index < column.chains.size(); ++index) {
        const Chain &chain = column.chains[index];
        if (chain.edits == 0) continue;
        const auto &items = dict.lookup(chain.key);
        if (!items.empty()) edited_chains.emplace_back(word_score(*items.front()) - chain.cost, index);
    }
    const size_t most_edited = kEditedChains;
    std::vector<bool> dropped(column.chains.size(), false);
    if (edited_chains.size() > most_edited) {
        std::nth_element(edited_chains.begin(), edited_chains.begin() + static_cast<std::ptrdiff_t>(most_edited),
                         edited_chains.end(), std::greater<>());
        for (auto at = edited_chains.begin() + static_cast<std::ptrdiff_t>(most_edited); at != edited_chains.end();
             ++at) {
            dropped[at->second] = true;
        }
    }
    size_t held = 0;
    for (size_t index = 0; index < column.chains.size(); ++index) {
        if (dropped[index]) continue;
        if (held != index) column.chains[held] = std::move(column.chains[index]);
        ++held;
    }
    column.chains.resize(held);
    for (size_t index = 0; index < column.chains.size(); ++index) {
        const Chain &chain = column.chains[index];
        const Column &before = columns_[chain.start];
        if (std::all_of(before.best.begin(), before.best.end(),
                        [](const std::vector<Step> &held) { return held.empty(); })) {
            continue;
        }
        const auto &items = dict.lookup(chain.key);
        if (items.empty()) continue;
        const double score = word_score(*items.front()) - chain.cost;
        const int changed = chain.slips > 0 ? 1 : 0;
        for (int lane = 0; lane < static_cast<int>(kLanes); ++lane) {
            const int slips = lane % 2;
            const int edits = lane / 2 + chain.edits;
            if ((!by_touch_ && (slips + changed > 1 || (edits > 0 && (slips | changed)))) || edits > kMostEdits) {
                continue;
            }
            const auto &held = before.best[static_cast<size_t>(lane)];
            for (size_t rank = 0; rank < held.size(); ++rank) {
                keep(column.best[static_cast<size_t>(2 * edits + (slips | changed))],
                     Step{held[rank].score + score, lane, end, index, rank});
            }
        }
    }
}

std::optional<double> SlipLattice::as_typed(size_t length) const {
    if (length >= columns_.size() || columns_[length].best[0].empty()) return std::nullopt;
    return columns_[length].best[0].front().score;
}

SlippedReading SlipLattice::traced(Step step) const {
    SlippedReading reading;
    reading.weight = step.score;
    bool last_word = true;
    while (step.end > 0) {
        const Chain &chain = columns_[step.end].chains[step.chain];
        reading.cost += chain.cost;
        reading.evidence = std::min(reading.evidence, chain.evidence);
        reading.edits += chain.edits;
        if (last_word && chain.slipped_last) {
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
        step = columns_[chain.start].best[static_cast<size_t>(step.lane)][step.rank];
    }
    std::reverse(reading.syllables.begin(), reading.syllables.end());
    std::reverse(reading.offsets.begin(), reading.offsets.end());
    for (size_t i = 0; i < reading.syllables.size(); ++i) {
        reading.cut.push_back(
            {reading.syllables[i], LoosePiece::Kind::Syllable, static_cast<size_t>(reading.offsets[i])});
    }
    return reading;
}

std::vector<SlippedReading> SlipLattice::slipped() const {
    std::vector<SlippedReading> out;
    if (columns_.empty()) return out;
    for (const Step &step : columns_.back().best[1]) out.push_back(traced(step));
    return out;
}

std::vector<SlippedReading> SlipLattice::edited() const {
    std::vector<SlippedReading> out;
    if (columns_.empty()) return out;
    for (size_t lane = 2; lane < kLanes; ++lane) {
        for (const Step &step : columns_.back().best[lane]) out.push_back(traced(step));
    }
    std::stable_sort(out.begin(), out.end(),
                     [](const SlippedReading &a, const SlippedReading &b) { return a.weight > b.weight; });
    std::vector<SlippedReading> distinct;
    for (SlippedReading &reading : out) {
        if (distinct.size() >= kOfferedEdits) break;
        const bool offered = std::any_of(distinct.begin(), distinct.end(), [&](const SlippedReading &held) {
            return held.syllables == reading.syllables;
        });
        if (!offered) distinct.push_back(std::move(reading));
    }
    return distinct;
}

} // namespace msime
