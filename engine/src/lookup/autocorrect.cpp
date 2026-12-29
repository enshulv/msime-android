#include "msime/lookup/autocorrect.h"

#include "msime/utf8.h"

#include <algorithm>
#include <atomic>
#include <cstdlib>
#include <tuple>
#include <unordered_map>

namespace msime {

namespace {

constexpr size_t kMaxInput = 32;
constexpr size_t kMinTypoLength = 3;
constexpr size_t kMaxPieceLength = 7;

enum Kind { kTransposition, kDeletion, kInsertion, kNeighbor, kSubstitution };

constexpr int kCost[] = {1, 2, 3, 4, 5};

struct Typo {
    const std::string *syllable;
    Kind kind;
};

using TypoTable = std::unordered_map<std::string, std::vector<Typo>>;

} // namespace

bool adjacent_keys(char first, char second) {
    struct Position {
        int row;
        int half_column;
    };
    static const std::unordered_map<char, Position> positions = [] {
        const std::string_view rows[] = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        std::unordered_map<char, Position> out;
        for (int row = 0; row < 3; ++row) {
            for (size_t column = 0; column < rows[row].size(); ++column) {
                out[rows[row][column]] = {row, static_cast<int>(column) * 2 + row};
            }
        }
        return out;
    }();
    const auto a = positions.find(first);
    const auto b = positions.find(second);
    if (a == positions.end() || b == positions.end()) return false;
    const int rows = std::abs(a->second.row - b->second.row);
    const int columns = std::abs(a->second.half_column - b->second.half_column);
    if (rows == 0) return columns == 2;
    return rows == 1 && columns < 2;
}

namespace {

void add_typo(TypoTable &table, const std::string &typed, const std::string &syllable, Kind kind) {
    if (typed.size() < kMinTypoLength || is_complete_syllable(typed)) return;
    auto &entries = table[typed];
    for (const auto &entry : entries) {
        if (entry.syllable == &syllable && entry.kind == kind) return;
    }
    entries.push_back({&syllable, kind});
}

TypoTable build_typos() {
    TypoTable table;
    for (const auto &syllable : intact_syllables()) {
        const size_t size = syllable.size();
        for (size_t i = 0; i + 1 < size; ++i) {
            std::string typed = syllable;
            std::swap(typed[i], typed[i + 1]);
            if (typed != syllable) add_typo(table, typed, syllable, kTransposition);
        }
        for (size_t i = 0; i < size; ++i) {
            add_typo(table, syllable.substr(0, i) + syllable.substr(i + 1), syllable, kDeletion);
            for (char ch = 'a'; ch <= 'z'; ++ch) {
                if (!adjacent_keys(ch, syllable[i])) continue;
                std::string typed = syllable;
                typed[i] = ch;
                add_typo(table, typed, syllable, kNeighbor);
            }
        }
        for (size_t i = 0; i <= size; ++i) {
            for (char ch = 'a'; ch <= 'z'; ++ch) {
                const bool near_before = i > 0 && adjacent_keys(ch, syllable[i - 1]);
                const bool near_after = i < size && adjacent_keys(ch, syllable[i]);
                if (!near_before && !near_after) continue;
                add_typo(table, syllable.substr(0, i) + ch + syllable.substr(i), syllable, kInsertion);
            }
        }
    }
    return table;
}

TypoTable build_substitutions() {
    TypoTable table;
    for (const auto &syllable : intact_syllables()) {
        for (size_t i = 0; i < syllable.size(); ++i) {
            for (char ch = 'a'; ch <= 'z'; ++ch) {
                if (ch == syllable[i]) continue;
                std::string typed = syllable;
                typed[i] = ch;
                add_typo(table, typed, syllable, kSubstitution);
            }
        }
    }
    return table;
}

const TypoTable &typos() {
    static const TypoTable table = build_typos();
    return table;
}

const TypoTable &substitutions() {
    static const TypoTable table = build_substitutions();
    return table;
}

std::atomic<bool> g_tables_prepared{false};

bool enabled(const CorrectionRules &rules, Kind kind) {
    switch (kind) {
    case kTransposition: return rules.transposition;
    case kDeletion: return rules.deletion;
    case kInsertion: return rules.insertion;
    case kNeighbor:
    case kSubstitution: return rules.neighbor;
    }
    return false;
}

struct Step {
    const std::string *syllable;
    size_t length;
    int errors;
    int cost;
    bool respaced;
};

std::vector<Step> steps_at(const std::string &input, size_t at, const CorrectionRules &rules, bool substitute) {
    std::vector<Step> out;
    const auto &complete = intact_syllable_set();
    for (size_t length = 1; length <= kMaxPieceLength && at + length <= input.size(); ++length) {
        const std::string piece = input.substr(at, length);
        const auto literal = complete.find(piece);
        if (literal != complete.end()) {
            out.push_back({&*literal, length, 0, 0, false});
            continue;
        }
        const size_t first = out.size();
        auto collect = [&](const TypoTable &table) {
            const auto found = table.find(piece);
            if (found == table.end()) return;
            for (const auto &typo : found->second) {
                if (!enabled(rules, typo.kind)) continue;
                const bool respaced = typo.kind == kDeletion || typo.kind == kInsertion;
                const auto same = std::find_if(out.begin() + static_cast<std::ptrdiff_t>(first), out.end(),
                                               [&](const Step &step) { return step.syllable == typo.syllable; });
                if (same == out.end()) {
                    out.push_back({typo.syllable, length, 1, kCost[typo.kind], respaced});
                } else {
                    same->cost = std::min(same->cost, kCost[typo.kind]);
                    same->respaced = same->respaced && respaced;
                }
            }
        };
        collect(typos());
        if (substitute) collect(substitutions());
    }
    return out;
}

struct Path {
    std::vector<const Step *> steps;
    int errors = 0;
    int cost = 0;
};

bool cheaper(const Path &a, const Path &b) {
    if (a.errors != b.errors) return a.errors < b.errors;
    if (a.cost != b.cost) return a.cost < b.cost;
    return std::lexicographical_compare(a.steps.begin(), a.steps.end(), b.steps.begin(), b.steps.end(),
                                        [](const Step *x, const Step *y) { return *x->syllable < *y->syllable; });
}

std::vector<CorrectedReading> search(const std::string &input, const CorrectionRules &rules, size_t limit,
                                     int max_errors, bool substitute) {
    const size_t n = input.size();
    std::vector<std::vector<Step>> steps(n);
    for (size_t at = 0; at < n; ++at) steps[at] = steps_at(input, at, rules, substitute);

    std::vector<std::vector<Path>> best(n + 1);
    best[n].push_back({});
    for (size_t at = n; at-- > 0;) {
        std::vector<Path> found;
        for (const auto &step : steps[at]) {
            for (const auto &rest : best[at + step.length]) {
                if (rest.errors + step.errors > max_errors) continue;
                Path path;
                path.errors = rest.errors + step.errors;
                path.cost = rest.cost + step.cost;
                path.steps.reserve(rest.steps.size() + 1);
                path.steps.push_back(&step);
                path.steps.insert(path.steps.end(), rest.steps.begin(), rest.steps.end());
                found.push_back(std::move(path));
            }
        }
        std::sort(found.begin(), found.end(), cheaper);
        if (found.size() > limit) found.resize(limit);
        best[at] = std::move(found);
    }

    std::vector<CorrectedReading> out;
    for (const auto &path : best[0]) {
        if (path.errors == 0) continue;
        CorrectedReading reading;
        reading.errors = path.errors;
        reading.cost = path.cost;
        int offset = 0;
        for (const auto *step : path.steps) {
            offset += static_cast<int>(step->length);
            reading.syllables.push_back(*step->syllable);
            reading.respaced = reading.respaced || step->respaced;
            reading.offsets.push_back(offset);
        }
        out.push_back(std::move(reading));
    }
    return out;
}

bool is_initial_letter(char ch) {
    return ch >= 'a' && ch <= 'z' && std::string_view("aeiouv").find(ch) == std::string_view::npos;
}

bool is_one_initial_among_syllables(const std::string &input) {
    std::vector<bool> visited(input.size() * 2, false);
    auto reaches = [&](auto &&self, size_t at, bool has_initial) -> bool {
        if (at == input.size()) return has_initial;
        const size_t state = at * 2 + (has_initial ? 1 : 0);
        if (visited[state]) return false;
        visited[state] = true;
        for (size_t length = 1; length <= kMaxPieceLength && at + length <= input.size(); ++length) {
            const std::string piece = input.substr(at, length);
            const bool lone_vowel_at_end = has_initial && length == 1 && at + 1 == input.size();
            if (is_complete_syllable(piece) && !lone_vowel_at_end && self(self, at + length, has_initial)) return true;
            const bool initial =
                (length == 1 && is_initial_letter(piece[0])) || piece == "zh" || piece == "ch" || piece == "sh";
            if (initial && !has_initial && self(self, at + length, true)) return true;
        }
        return false;
    };
    return reaches(reaches, 0, false);
}

} // namespace

void prepare_correction_tables() {
    typos();
    substitutions();
    g_tables_prepared = true;
}

bool correction_tables_prepared() {
    return g_tables_prepared;
}

bool is_intentional_spelling(const std::string &input) {
    if (input.find('\'') != std::string::npos) return true;
    std::string tail;
    split_partial_input(input, &tail);
    if (tail.empty() || is_pinyin_prefix(tail)) return true;
    return is_one_initial_among_syllables(input);
}

std::vector<CorrectedReading> correct_readings(const std::string &input, const CorrectionRules &rules, size_t limit,
                                               int max_errors) {
    if (!rules.any() || input.size() < kMinTypoLength || input.size() > kMaxInput) return {};
    auto readings = search(input, rules, limit, max_errors, false);
    if (readings.empty() && rules.neighbor) readings = search(input, rules, limit, max_errors, true);
    return readings;
}

} // namespace msime
