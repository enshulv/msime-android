#include "schemes/grid_segmentation.h"

#include "msime/resources/local_tables.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <tuple>
#include <unordered_map>

namespace msime {

namespace {

constexpr size_t kBeam = 48;
constexpr size_t kQueried = 24;
constexpr size_t kLongestSyllable = 6;

struct Partial {
    std::vector<std::string> syllables;
    double prior = 0;
    bool complete = true;
};

bool ordered_before(const Partial &a, const Partial &b) {
    if (a.syllables.size() != b.syllables.size()) return a.syllables.size() < b.syllables.size();
    if (a.complete != b.complete) return a.complete;
    if (a.prior != b.prior) return a.prior > b.prior;
    return a.syllables < b.syllables;
}

enum class Frequency { Syllables, Words };

class Priors {
  public:
    Priors(const Dictionary &dictionary, Frequency frequency) : dictionary_(dictionary), frequency_(frequency) {}

    double of_syllable(const std::string &syllable) const {
        const std::string key = canonical_umlaut(syllable);
        const std::optional<int64_t> counted =
            frequency_ == Frequency::Syllables ? syllable_frequency(key) : std::nullopt;
        const int64_t weight = counted ? *counted : dictionary_.syllable_weight(key);
        return std::log10(static_cast<double>(std::max<int64_t>(weight, 0)) + 1.0);
    }

    double of_prefix(const std::string &prefix) {
        const auto found = prefixes_.find(prefix);
        if (found != prefixes_.end()) return found->second;
        double best = 0;
        for (const auto &syllable : intact_syllables()) {
            if (starts_with(syllable, prefix)) best = std::max(best, of_syllable(syllable));
        }
        prefixes_.emplace(prefix, best);
        return best;
    }

  private:
    const Dictionary &dictionary_;
    Frequency frequency_;
    std::unordered_map<std::string, double> prefixes_;
};

struct Spelling {
    std::vector<std::string> segments;
    size_t stranded = 0;
    double prior = 0;
    bool reachable = false;

    bool beats(const Spelling &other) const {
        if (!other.reachable) return true;
        return std::make_tuple(stranded, segments.size(), -prior) <
               std::make_tuple(other.stranded, other.segments.size(), -other.prior);
    }
};

bool keeps_locks(const GridConstraints &constraints, size_t from, const std::string &piece) {
    size_t at = 0;
    for (const auto &syllable : constraints.locked) {
        if (from == at) return piece == syllable;
        if (from < at) return false;
        at += syllable.size();
    }
    if (from < at) return false;
    return from != at || !constraints.initial || piece.front() == constraints.initial;
}

} // namespace

bool GridSegmenter::fits(const GridConstraints &constraints, size_t from, const std::string &piece) const {
    const GridInput &input = constraints.input;
    if (from + piece.size() > input.codes.size()) return false;
    if (!keeps_locks(constraints, from, piece)) return false;
    for (size_t i = 0; i < piece.size(); ++i) {
        if (grid_code_of(grid(), piece[i]) != input.codes[from + i] || !input.allows(from + i, piece[i])) return false;
    }
    return std::none_of(constraints.cuts.begin(), constraints.cuts.end(),
                        [&](size_t cut) { return cut > from && cut < from + piece.size(); });
}

std::vector<std::string> GridSegmenter::readings(const GridConstraints &constraints, size_t from,
                                                 const Dictionary &dictionary) const {
    const std::string &codes = constraints.input.codes;
    const size_t remaining = codes.size() - from;
    size_t limit = kLongestSyllable;
    for (const size_t cut : constraints.cuts) {
        if (cut > from) limit = std::min(limit, cut - from);
    }
    struct Listed {
        std::string syllable;
        size_t covered = 0;
        size_t length = 0;
        double prior = 0;
    };
    Priors priors(dictionary, Frequency::Syllables);
    std::vector<Listed> listed;
    for (const auto &entry : table_.coded_syllables()) {
        const std::string &syllable = entry.first;
        if (syllable.size() > limit) continue;
        if (constraints.initial && syllable.front() != constraints.initial) continue;
        const size_t covered = std::min(syllable.size(), remaining);
        bool matches = true;
        for (size_t i = 0; i < covered && matches; ++i) {
            matches = entry.second[i] == codes[from + i] && constraints.input.allows(from + i, syllable[i]);
        }
        const size_t length = remaining >= 2 ? syllable.size() : 0;
        if (matches) listed.push_back({syllable, covered, length, priors.of_syllable(syllable)});
    }
    std::sort(listed.begin(), listed.end(), [](const Listed &a, const Listed &b) {
        return std::make_tuple(b.covered, a.length, b.prior, a.syllable) <
               std::make_tuple(a.covered, b.length, a.prior, b.syllable);
    });
    std::vector<std::string> syllables;
    syllables.reserve(listed.size());
    for (auto &item : listed) syllables.push_back(std::move(item.syllable));
    return syllables;
}

std::vector<std::string> GridSegmenter::initials(const GridConstraints &constraints, size_t at) const {
    std::vector<std::string> letters;
    for (const char letter : grid_letters(grid(), constraints.input.codes[at])) {
        const bool starts_syllable = letter != 'i' && letter != 'u' && letter != 'v';
        if (starts_syllable && constraints.input.allows(at, letter)) {
            letters.emplace_back(1, static_cast<char>(letter - 'a' + 'A'));
        }
    }
    return letters;
}

std::vector<std::string> GridSegmenter::heads(const GridConstraints &constraints) const {
    std::vector<std::string> found;
    const std::string &codes = constraints.input.codes;
    for (size_t length = 1; length <= std::min(kLongestSyllable, codes.size()); ++length) {
        for (const auto &piece : table_.pieces_for(codes.substr(0, length))) {
            if (piece.complete && fits(constraints, 0, piece.piece)) found.push_back(piece.piece);
        }
    }
    return found;
}

std::vector<GridPath> GridSegmenter::paths(const GridConstraints &constraints, const Dictionary &dictionary) const {
    const std::string &codes = constraints.input.codes;
    const size_t length = codes.size();
    Priors priors(dictionary, Frequency::Syllables);
    std::vector<std::vector<Partial>> beam(length + 1);
    beam[0].push_back(Partial{});
    std::vector<Partial> finished;
    size_t locked_codes = 0;
    for (const auto &syllable : constraints.locked) locked_codes += syllable.size();
    const bool ends_cut = std::find(constraints.cuts.begin(), constraints.cuts.end(), length) != constraints.cuts.end();

    for (size_t from = 0; from < length; ++from) {
        auto &current = beam[from];
        std::sort(current.begin(), current.end(), ordered_before);
        if (current.size() > kBeam) current.resize(kBeam);
        if (current.empty()) continue;

        for (size_t size = 1; size <= std::min(kLongestSyllable, length - from); ++size) {
            const bool last = from + size == length;
            for (const auto &piece : table_.pieces_for(codes.substr(from, size))) {
                if (!fits(constraints, from, piece.piece)) continue;
                const bool locked_here = from < locked_codes;
                if (!piece.complete && !locked_here && (!last || ends_cut)) continue;
                const double prior = piece.complete ? priors.of_syllable(piece.piece) : priors.of_prefix(piece.piece);
                for (const auto &head : current) {
                    Partial next = head;
                    next.syllables.push_back(piece.piece);
                    next.prior += prior;
                    next.complete = piece.complete;
                    (last ? finished : beam[from + size]).push_back(std::move(next));
                }
            }
        }
    }

    std::sort(finished.begin(), finished.end(), ordered_before);
    if (finished.size() > kQueried) finished.resize(kQueried);
    std::vector<GridPath> paths;
    paths.reserve(finished.size());
    for (auto &partial : finished) paths.push_back(GridPath{std::move(partial.syllables), partial.complete});
    return paths;
}

std::vector<std::string> GridSegmenter::spell(const GridConstraints &constraints, size_t from,
                                              const Dictionary &dictionary) const {
    const std::string &codes = constraints.input.codes;
    const size_t length = codes.size();
    Priors priors(dictionary, Frequency::Words);
    std::vector<Spelling> best(length + 1);
    best[from].reachable = true;

    for (size_t at = from; at < length; ++at) {
        if (!best[at].reachable) continue;
        const auto extend = [&](const std::string &segment, bool stranded, double prior) {
            Spelling next = best[at];
            next.segments.push_back(segment);
            next.stranded += stranded ? 1 : 0;
            next.prior += prior;
            Spelling &held = best[at + segment.size()];
            if (next.beats(held)) held = std::move(next);
        };
        for (size_t size = 1; size <= std::min(kLongestSyllable, length - at); ++size) {
            for (const auto &piece : table_.pieces_for(codes.substr(at, size))) {
                if (!fits(constraints, at, piece.piece)) continue;
                if (!piece.complete && at + size != length) continue;
                extend(piece.piece, false,
                       piece.complete ? priors.of_syllable(piece.piece) : priors.of_prefix(piece.piece));
            }
        }
        std::string initial;
        double frequency = -1;
        for (const char letter : grid_letters(grid(), codes[at])) {
            const std::string piece(1, letter);
            if (!constraints.input.allows(at, letter)) continue;
            const double weight = is_pinyin_prefix(piece) ? priors.of_prefix(piece) : -0.5;
            if (weight > frequency) {
                frequency = weight;
                initial = piece;
            }
        }
        if (!initial.empty()) extend(initial, true, 0);
    }
    return best[length].segments;
}

} // namespace msime
