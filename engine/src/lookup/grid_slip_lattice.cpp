#include "lookup/grid_slip_lattice.h"

#include "lookup/lattice_words.h"

#include <algorithm>
#include <cmath>

namespace msime {

namespace {

constexpr size_t kLongestWord = 6;
constexpr size_t kPaths = 3;
constexpr int kLeastOdds = 20;
constexpr double kSlipCost = 0.5;
constexpr double kOddsWeight = 3.0;

bool same_key(const GridKey &a, const GridKey &b) {
    return a.code == b.code && a.precise == b.precise && a.only == b.only && a.cut_before == b.cut_before &&
           a.landing.near == b.landing.near && a.landing.odds == b.landing.odds;
}

bool admits(const GridKey &key, char letter) {
    return (!key.precise || key.precise == letter) && (!key.only || key.only == letter);
}

bool meant_instead(const GridKey &key, size_t at, KeyGrid grid) {
    const char near = key.landing.near[at];
    return near != key.code && key.landing.odds[at] >= kLeastOdds && grid_is_code(grid, near);
}

} // namespace

bool GridSlipLattice::strays(const GridKey &key) const {
    if (!key.strayable()) return false;
    for (size_t i = 0; i < kLandingKeys && key.landing.near[i]; ++i) {
        if (key.landing.near[i] != key.code && key.landing.odds[i] >= kLeastOdds) return true;
    }
    return false;
}

void GridSlipLattice::respell(KeyGrid grid) {
    if (spelled_grid_ == grid) return;
    spelled_grid_ = grid;
    syllables_.clear();
    const SpellingTable table(grid);
    for (const auto &entry : table.coded_syllables()) {
        if (spoken_syllable(entry.first)) syllables_[entry.second].push_back(entry.first);
    }
    keys_.clear();
    columns_.clear();
}

void GridSlipLattice::follow(const std::vector<GridKey> &keys, KeyGrid grid, const Dictionary &dict) {
    respell(grid);
    grid_ = grid;
    size_t kept = 0;
    if (dict_ == &dict && revision_ == dict.contents() && !columns_.empty()) {
        const size_t shared = std::min(keys.size(), keys_.size());
        while (kept < shared && same_key(keys[kept], keys_[kept])) ++kept;
    }
    dict_ = &dict;
    revision_ = dict.contents();
    keys_ = keys;
    columns_.resize(kept + 1);
    columns_.front().best = {};
    columns_.front().best[0] = {Step{}};
    for (size_t end = kept + 1; end <= keys_.size(); ++end) {
        columns_.emplace_back();
        extend(end, dict);
    }
}

std::vector<GridSlipLattice::Piece> GridSlipLattice::pieces_ending_at(size_t end) const {
    std::vector<Piece> out;
    std::string code;
    for (size_t length = 1; length <= std::min(kLongestSyllable, end); ++length) {
        const size_t start = end - length;
        code.insert(code.begin(), keys_[start].code);
        const auto offer = [&](const std::string &spelled, size_t strayed, double cost) {
            const auto found = syllables_.find(spelled);
            if (found == syllables_.end()) return;
            for (const std::string &syllable : found->second) {
                bool admitted = true;
                for (size_t i = 0; i < length && admitted; ++i) {
                    admitted = i == strayed || admits(keys_[start + i], syllable[i]);
                }
                if (admitted) out.push_back({syllable, strayed < length ? 1 : 0, cost});
            }
        };
        offer(code, length, 0);
        for (size_t at = 0; at < length; ++at) {
            const GridKey &key = keys_[start + at];
            if (!key.strayable()) continue;
            for (size_t i = 0; i < kLandingKeys && key.landing.near[i]; ++i) {
                if (!meant_instead(key, i, grid_)) continue;
                std::string meant = code;
                meant[at] = key.landing.near[i];
                offer(meant, at,
                      kSlipCost -
                          kOddsWeight * std::log10(static_cast<double>(key.landing.odds[i]) / kAsLikelyAsTyped));
            }
        }
        if (keys_[start].cut_before) break;
    }
    return out;
}

void GridSlipLattice::extend(size_t end, const Dictionary &dict) {
    Column &column = columns_[end];
    const auto add = [&](Chain chain) {
        if (dict.has_prefix(chain.key)) column.chains.push_back(std::move(chain));
    };
    for (const Piece &piece : pieces_ending_at(end)) {
        const std::string syllable = canonical_umlaut(piece.syllable);
        const size_t start = end - piece.syllable.size();
        add({start, syllable, piece.slips, piece.cost});
        for (const Chain &open : columns_[start].chains) {
            if (open.slips + piece.slips > kMostSlips) continue;
            const auto words = static_cast<size_t>(std::count(open.key.begin(), open.key.end(), '\''));
            if (words + 1 >= kLongestWord) continue;
            add({open.start, open.key + "'" + syllable, open.slips + piece.slips, open.cost + piece.cost});
        }
    }
    for (size_t index = 0; index < column.chains.size(); ++index) {
        const Chain &chain = column.chains[index];
        const Column &before = columns_[chain.start];
        if (std::all_of(before.best.begin(), before.best.end(),
                        [](const std::vector<Step> &held) { return held.empty(); })) {
            continue;
        }
        const auto &items = dict.lookup(chain.key);
        if (items.empty()) continue;
        const double score = lattice_word_score(*items.front()) - chain.cost;
        for (int slips = 0; slips + chain.slips <= kMostSlips; ++slips) {
            const auto &held = before.best[static_cast<size_t>(slips)];
            for (size_t rank = 0; rank < held.size(); ++rank) {
                const Step step{held[rank].score + score, held[rank].cost + chain.cost, end, index, slips, rank};
                auto &best = column.best[static_cast<size_t>(slips + chain.slips)];
                const auto after =
                    std::find_if(best.begin(), best.end(), [&](const Step &other) { return other.score < step.score; });
                best.insert(after, step);
                if (best.size() > kPaths) best.pop_back();
            }
        }
    }
}

GridSlipReading GridSlipLattice::traced(Step step, int slips) const {
    GridSlipReading reading;
    reading.weight = step.score;
    reading.cost = step.cost;
    reading.slips = slips;
    while (step.end > 0) {
        const Chain &chain = columns_[step.end].chains[step.chain];
        const Segments syllables = split_key(chain.key);
        reading.syllables.insert(reading.syllables.begin(), syllables.begin(), syllables.end());
        step = columns_[chain.start].best[static_cast<size_t>(step.before)][step.rank];
    }
    return reading;
}

std::vector<GridSlipReading> GridSlipLattice::ending_at(size_t length, int slips) const {
    std::vector<GridSlipReading> out;
    if (length == 0 || length >= columns_.size()) return out;
    for (const Step &step : columns_[length].best[static_cast<size_t>(slips)]) out.push_back(traced(step, slips));
    return out;
}

bool GridSlipLattice::starts_a_syllable(const std::vector<GridKey> &keys, size_t from) const {
    std::string code;
    for (size_t i = from; i < keys.size(); ++i) code.push_back(keys[i].code);
    return std::any_of(syllables_.begin(), syllables_.end(), [&](const auto &entry) {
        return entry.first.size() > code.size() && entry.first.rfind(code, 0) == 0;
    });
}

} // namespace msime
