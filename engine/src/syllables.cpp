#include "msime/syllables.h"

#include "msime/utf8.h"

#include <algorithm>
#include <optional>
#include <tuple>
#include <unordered_map>
#include <utility>

namespace msime {

namespace {
const char *const kSyllableData[] = {
#include "syllable_data.inc"
};
constexpr size_t kSyllableCount = sizeof(kSyllableData) / sizeof(kSyllableData[0]);
} // namespace

const std::vector<std::string> &intact_syllables() {
    static const std::vector<std::string> list = [] {
        std::vector<std::string> v;
        v.reserve(kSyllableCount);
        for (size_t i = 0; i < kSyllableCount; ++i) v.emplace_back(kSyllableData[i]);
        return v;
    }();
    return list;
}

const std::unordered_set<std::string> &intact_syllable_set() {
    static const std::unordered_set<std::string> set = [] {
        const auto &list = intact_syllables();
        return std::unordered_set<std::string>(list.begin(), list.end());
    }();
    return set;
}

const std::unordered_set<std::string> &pinyin_prefix_set() {
    static const std::unordered_set<std::string> set = [] {
        std::unordered_set<std::string> result;
        for (const auto &syllable : intact_syllables()) {
            for (size_t i = 1; i <= syllable.size(); ++i) {
                result.insert(syllable.substr(0, i));
            }
        }
        return result;
    }();
    return set;
}

bool is_complete_syllable(std::string_view text) {
    return intact_syllable_set().count(std::string(text)) != 0;
}

bool is_pinyin_prefix(std::string_view text) {
    return pinyin_prefix_set().count(std::string(text)) != 0;
}

bool has_only_complete_syllables(const Segments &segments) {
    if (segments.empty()) return false;
    for (const auto &segment : segments) {
        if (!is_complete_syllable(segment)) return false;
    }
    return true;
}

Segments split_key(std::string_view key) {
    if (key.empty()) return {};
    return split(key, '\'');
}

std::string join_key(const Segments &segments, char separator) {
    std::string out;
    for (size_t i = 0; i < segments.size(); ++i) {
        if (i != 0) out.push_back(separator);
        out.append(segments[i]);
    }
    return out;
}

bool is_jqxy_v_alias(std::string_view syllable) {
    if (syllable.size() < 2) return false;
    char first = syllable[0];
    if (first != 'j' && first != 'q' && first != 'x' && first != 'y') return false;
    return syllable.find('v') != std::string_view::npos;
}

std::string canonical_umlaut(std::string syllable) {
    if (is_jqxy_v_alias(syllable)) {
        for (char &ch : syllable) {
            if (ch == 'v') ch = 'u';
        }
        return syllable;
    }
    if (syllable == "nue") return "nve";
    if (syllable == "lue") return "lve";
    return syllable;
}

std::string canonical_key(std::string_view key) {
    Segments segments = split_key(key);
    for (auto &segment : segments) segment = canonical_umlaut(std::move(segment));
    return join_key(segments);
}

SyllableGraph build_syllable_graph(const std::string &pinyin) {
    SyllableGraph graph;
    graph.length = pinyin.size();
    graph.edges.resize(pinyin.size() + 1);
    if (pinyin.empty() || pinyin.find('\'') != std::string::npos) return graph;

    size_t max_len = 0;
    for (const auto &syllable : intact_syllables()) {
        max_len = std::max(max_len, syllable.size());
    }
    const auto &valid = intact_syllable_set();
    for (size_t start = 0; start < pinyin.size(); ++start) {
        const size_t last_end = std::min(pinyin.size(), start + max_len);
        for (size_t end = last_end; end > start; --end) {
            std::string piece = pinyin.substr(start, end - start);
            if (valid.count(piece) != 0) {
                graph.edges[start].push_back(SyllableEdge{end, std::move(piece)});
            }
        }
    }
    // Drop edges that cannot reach the end of the input.
    std::vector<bool> reaches_end(pinyin.size() + 1, false);
    reaches_end[pinyin.size()] = true;
    for (size_t start = pinyin.size(); start-- > 0;) {
        auto &edges = graph.edges[start];
        edges.erase(std::remove_if(edges.begin(), edges.end(),
                                   [&](const SyllableEdge &edge) { return !reaches_end[edge.end]; }),
                    edges.end());
        reaches_end[start] = !edges.empty();
    }
    return graph;
}

std::vector<Segments> enumerate_complete_segmentations(const SyllableGraph &graph, size_t path_limit) {
    std::vector<Segments> result;
    if (path_limit == 0 || graph.length == 0 || graph.edges.size() != graph.length + 1) return result;
    Segments current;
    std::vector<std::pair<size_t, size_t>> path{{0, 0}};
    while (!path.empty() && result.size() < path_limit) {
        const size_t position = path.back().first;
        const size_t next = path.back().second;
        if (position == graph.length) result.push_back(current);
        if (position == graph.length || next >= graph.edges[position].size()) {
            path.pop_back();
            if (!current.empty()) current.pop_back();
            continue;
        }
        const SyllableEdge &edge = graph.edges[position][next];
        ++path.back().second;
        current.push_back(edge.syllable);
        path.emplace_back(edge.end, 0);
    }
    return result;
}

std::vector<Segments> enumerate_segmentations(const std::string &pinyin, size_t path_limit) {
    return enumerate_complete_segmentations(build_syllable_graph(pinyin), path_limit);
}

Segments cut_greedy(const std::string &pinyin, bool intact_only) {
    // Longest-match greedy over the syllable set.
    Segments result;
    size_t pos = 0;
    while (pos < pinyin.size()) {
        size_t best_end = 0;
        std::string best;
        size_t max_len = std::min<size_t>(6, pinyin.size() - pos);
        for (size_t len = max_len; len >= 1; --len) {
            std::string piece = pinyin.substr(pos, len);
            if (is_complete_syllable(piece) &&
                (!intact_only || piece.size() >= 2 || piece == "a" || piece == "e" || piece == "o")) {
                best_end = pos + len;
                best = piece;
                break;
            }
        }
        if (best_end == 0) {
            best = pinyin.substr(pos, 1);
            best_end = pos + 1;
        }
        result.push_back(best);
        pos = best_end;
    }
    return result;
}

static void collect_paths(const std::string &pinyin, bool intact_only, size_t limit, std::vector<Segments> &out) {
    const auto &valid = intact_syllable_set();
    std::unordered_map<size_t, std::vector<Segments>> memo;
    auto solve = [&](auto &&self, size_t index) -> std::vector<Segments> {
        if (index == pinyin.size()) return {Segments{}};
        auto found = memo.find(index);
        if (found != memo.end()) return found->second;
        std::vector<Segments> paths;
        for (size_t end = std::min(pinyin.size(), index + 6); end > index; --end) {
            std::string piece = pinyin.substr(index, end - index);
            if (!valid.count(piece)) continue;
            if (intact_only && piece.size() == 1 && piece != "a" && piece != "e" && piece != "o") continue;
            auto suffix = self(self, end);
            for (const auto &tail : suffix) {
                Segments path;
                path.reserve(tail.size() + 1);
                path.push_back(piece);
                path.insert(path.end(), tail.begin(), tail.end());
                paths.push_back(std::move(path));
                if (paths.size() >= limit) break;
            }
            if (paths.size() >= limit) break;
        }
        memo[index] = paths;
        return paths;
    };
    out = solve(solve, 0);
    if (out.empty()) return;
    size_t best = out.front().size();
    for (const auto &path : out) best = std::min(best, path.size());
    std::vector<Segments> filtered;
    for (auto &path : out) {
        if (path.size() == best) filtered.push_back(std::move(path));
    }
    out = std::move(filtered);
    std::stable_sort(out.begin(), out.end());
    out.erase(std::unique(out.begin(), out.end()), out.end());
    if (out.size() > limit) out.resize(limit);
}

Segments cut_min_segments(const std::string &pinyin, bool intact_only) {
    std::vector<Segments> paths;
    collect_paths(pinyin, intact_only, 32, paths);
    if (paths.empty()) {
        return cut_greedy(pinyin, intact_only);
    }
    return paths.front();
}

bool is_complete_pinyin_input(std::string_view pinyin) {
    if (pinyin.empty()) return false;
    std::string input(pinyin);
    if (input.find('\'') != std::string::npos) {
        for (const auto &segment : split_key(input)) {
            if (!is_complete_syllable(segment)) return false;
        }
        return true;
    }
    auto graph = build_syllable_graph(input);
    return !enumerate_complete_segmentations(graph, 1).empty();
}

Segments split_partial_input(const std::string &pinyin, std::string *tail) {
    // Try longest prefix that cuts into complete syllables; remainder is tail.
    for (size_t len = pinyin.size(); len >= 1; --len) {
        std::string head = pinyin.substr(0, len);
        auto segs = enumerate_segmentations(head, 1);
        if (!segs.empty()) {
            std::string rest = pinyin.substr(len);
            if (rest.empty()) {
                if (tail) tail->clear();
                return segs.front();
            }
            if (is_pinyin_prefix(rest)) {
                if (tail) *tail = rest;
                return segs.front();
            }
        }
    }
    if (tail) *tail = pinyin;
    return {};
}

namespace {

struct LooseCost {
    size_t stray = 0;
    size_t unfinished = 0;
    size_t pieces = 0;

    bool operator<(const LooseCost &other) const {
        return std::tie(stray, unfinished, pieces) < std::tie(other.stray, other.unfinished, other.pieces);
    }
};

struct LooseState {
    LooseCost cost;
    std::vector<LooseCut> cuts;
};

bool starts_as_initial(char ch) {
    return ch >= 'a' && ch <= 'z' && std::string_view("aeiouv").find(ch) == std::string_view::npos;
}

std::optional<LoosePiece::Kind> loose_kind(std::string_view piece, bool closes_chunk) {
    const bool voiced = piece.find_first_of("aeiouv") != std::string_view::npos;
    if (voiced && is_complete_syllable(piece)) return LoosePiece::Kind::Syllable;
    const bool initial =
        (piece.size() == 1 && starts_as_initial(piece.front())) || piece == "zh" || piece == "ch" || piece == "sh";
    if (initial) return LoosePiece::Kind::Initial;
    if (closes_chunk && is_pinyin_prefix(piece)) return LoosePiece::Kind::Unfinished;
    return std::nullopt;
}

} // namespace

std::vector<LooseCut> loose_segmentations(std::string_view input, size_t limit) {
    constexpr size_t kLongest = 6;
    const size_t length = input.size();
    std::vector<std::optional<LooseState>> states(length + 1);
    states[0] = LooseState{{}, {LooseCut{}}};
    const auto reach = [&](size_t at, const LooseState &from, const LoosePiece *piece) {
        LooseCost cost = from.cost;
        if (piece) {
            ++cost.pieces;
            cost.stray += piece->kind == LoosePiece::Kind::Stray ? 1 : 0;
            const bool unfinished =
                piece->kind == LoosePiece::Kind::Initial || piece->kind == LoosePiece::Kind::Unfinished;
            cost.unfinished += unfinished ? 1 : 0;
        }
        std::optional<LooseState> &held = states[at];
        if (held && held->cost < cost) return;
        if (!held || cost < held->cost) held = LooseState{cost, {}};
        for (const LooseCut &cut : from.cuts) {
            if (held->cuts.size() >= limit) break;
            held->cuts.push_back(cut);
            LooseCut &extended = held->cuts.back();
            if (piece)
                extended.push_back(*piece);
            else if (!extended.empty())
                extended.back().end = at;
        }
    };
    for (size_t at = 0; at < length; ++at) {
        if (!states[at]) continue;
        const LooseState &from = *states[at];
        if (input[at] == '\'') {
            reach(at + 1, from, nullptr);
            continue;
        }
        bool read = false;
        for (size_t size = std::min(kLongest, length - at); size > 0; --size) {
            const std::string_view text = input.substr(at, size);
            if (text.find('\'') != std::string_view::npos) continue;
            const bool closes = at + size == length || input[at + size] == '\'';
            const auto kind = loose_kind(text, closes);
            if (!kind) continue;
            const LoosePiece piece{std::string(text), *kind, at + size};
            reach(at + size, from, &piece);
            read = true;
        }
        if (read) continue;
        const LoosePiece stray{std::string(1, input[at]), LoosePiece::Kind::Stray, at + 1};
        reach(at + 1, from, &stray);
    }
    if (!states[length]) return {};
    return std::move(states[length]->cuts);
}

} // namespace msime
