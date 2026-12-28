#pragma once

#include <cstddef>
#include <string>
#include <string_view>
#include <unordered_set>
#include <vector>

namespace msime {

using Segments = std::vector<std::string>;

// All complete Hanyu Pinyin syllables, including the j/q/x/y + v aliases.
const std::vector<std::string> &intact_syllables();
const std::unordered_set<std::string> &intact_syllable_set();
const std::unordered_set<std::string> &pinyin_prefix_set();

bool is_complete_syllable(std::string_view text);
bool is_pinyin_prefix(std::string_view text);
bool has_only_complete_syllables(const Segments &segments);

// Split a canonical key ("ni'hao") into syllables; join does the inverse.
Segments split_key(std::string_view key);
std::string join_key(const Segments &segments, char separator = '\'');

// j/q/x/y + v -> u, n/l + ue -> ve (dictionary canonical spelling).
std::string canonical_umlaut(std::string syllable);
std::string canonical_key(std::string_view key);
bool is_jqxy_v_alias(std::string_view syllable);

// Every way to cut `pinyin` into complete syllables. When `raw` has an
// apostrophe only the marked cut is produced.
struct SyllableEdge {
    size_t end = 0;
    std::string syllable;
};
struct SyllableGraph {
    size_t length = 0;
    std::vector<std::vector<SyllableEdge>> edges;
};
SyllableGraph build_syllable_graph(const std::string &pinyin);
std::vector<Segments> enumerate_complete_segmentations(const SyllableGraph &graph, size_t path_limit = 32);
std::vector<Segments> enumerate_segmentations(const std::string &pinyin, size_t path_limit = 32);

// Minimum-segment cut, and all cuts sharing that minimum count.
Segments cut_greedy(const std::string &pinyin, bool intact_only = false);
Segments cut_min_segments(const std::string &pinyin, bool intact_only = false);
bool is_complete_pinyin_input(std::string_view pinyin);

// True when every character of `key` can be consumed as complete syllables.
// Useful for "typed full pinyin" vs "partial syllable" classification.

// Builds the canonical key for a partial syllable tail: e.g. "nih" -> {"ni","h"}.
// Returns the longest complete prefix split plus the raw tail.
Segments split_partial_input(const std::string &pinyin, std::string *tail);

struct LoosePiece {
    enum class Kind { Syllable, Initial, Unfinished, Stray };
    std::string text;
    Kind kind = Kind::Syllable;
    size_t end = 0;
    std::string letters = {};
};
using LooseCut = std::vector<LoosePiece>;
std::vector<LooseCut> loose_segmentations(std::string_view input, size_t limit = 1);

} // namespace msime
