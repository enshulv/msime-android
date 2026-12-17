#include "msime/nine_key.h"

#include "msime/fuzzy.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <unordered_set>

namespace msime {

namespace {

constexpr const char *kNineKeypad = "22233344455566677778889999";
constexpr const char *kFourteenKeypad = "abcdedggujjlmbooqeatucqztz";
constexpr const char *kEighteenKeypad = "abxswffhijjlmbipqrsruvwxyz";
constexpr const char *kNineKeyGroups[10] = {"", "", "abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"};
constexpr const char *kFourteenKeyGroups[] = {"qw", "er", "ty", "ui", "op", "as", "df",
                                              "gh", "jk", "l", "zx", "cv", "bn", "m"};
constexpr const char *kEighteenKeyGroups[] = {"q", "we", "rt", "y", "u", "io", "p", "a", "sd",
                                              "fg", "h", "jk", "l", "z", "xc", "v", "bn", "m"};

} // namespace

const char *grid_keypad(KeyGrid grid) {
    switch (grid) {
        case KeyGrid::NineKey: return kNineKeypad;
        case KeyGrid::FourteenKey: return kFourteenKeypad;
        case KeyGrid::EighteenKey: return kEighteenKeypad;
    }
    return kNineKeypad;
}

char grid_code_of(KeyGrid grid, char letter) {
    if (letter >= 'A' && letter <= 'Z') letter = static_cast<char>(letter - 'A' + 'a');
    if (letter < 'a' || letter > 'z') return 0;
    return grid_keypad(grid)[letter - 'a'];
}

std::string grid_letters(KeyGrid grid, char code) {
    switch (grid) {
        case KeyGrid::NineKey:
            if (code >= '0' && code <= '9') return kNineKeyGroups[code - '0'];
            return {};
        case KeyGrid::FourteenKey:
            for (const char *group : kFourteenKeyGroups) {
                if (group[0] == code) return group;
            }
            return {};
        case KeyGrid::EighteenKey:
            for (const char *group : kEighteenKeyGroups) {
                if (group[0] == code) return group;
            }
            return {};
    }
    return {};
}

bool grid_is_code(KeyGrid grid, char code) {
    if (grid == KeyGrid::NineKey) return code >= '2' && code <= '9';
    return !grid_letters(grid, code).empty();
}

std::string grid_encode(KeyGrid grid, const std::string &pinyin) {
    std::string out;
    out.reserve(pinyin.size());
    for (char ch : pinyin) {
        if (ch >= 'a' && ch <= 'z') {
            out.push_back(grid_code_of(grid, ch));
        }
    }
    return out;
}

SpellingTable::SpellingTable(KeyGrid grid) : grid_(grid) {
    std::unordered_set<std::string> seen;
    for (const auto &syllable : intact_syllables()) {
        for (size_t end = 1; end <= syllable.size(); ++end) {
            std::string prefix = syllable.substr(0, end);
            if (!seen.insert(prefix).second) continue;
            std::string code = grid_encode(grid, prefix);
            by_code_[code].push_back(SpellingPiece{prefix, prefix == syllable});
        }
        syllables_.emplace_back(syllable, grid_encode(grid, syllable));
    }
    // Sort each code bucket: complete pieces first, then longer pieces, then lexicographic.
    for (auto &entry : by_code_) {
        std::sort(entry.second.begin(), entry.second.end(), [](const SpellingPiece &a, const SpellingPiece &b) {
            if (a.complete != b.complete) return a.complete > b.complete;
            if (a.piece.size() != b.piece.size()) return a.piece.size() > b.piece.size();
            return a.piece < b.piece;
        });
    }
}

const std::vector<SpellingPiece> &SpellingTable::pieces_for(const std::string &code) const {
    static const std::vector<SpellingPiece> empty;
    auto found = by_code_.find(code);
    return found == by_code_.end() ? empty : found->second;
}

std::vector<std::string> SpellingTable::spellings_for(const std::string &code, size_t limit) const {
    std::vector<std::string> result;
    if (code.empty()) return result;
    // Complete syllables whose code matches the start of `code` (the user is
    // partway through typing the syllable) or that complete the whole run.
    for (const auto &entry : syllables_) {
        const auto &syllable = entry.first;
        const auto &syllable_code = entry.second;
        bool matches = starts_with(code, syllable_code) || starts_with(syllable_code, code);
        if (!matches) continue;
        result.push_back(syllable);
    }
    std::sort(result.begin(), result.end(), [&](const std::string &a, const std::string &b) {
        const std::string ca = grid_encode(grid_, a), cb = grid_encode(grid_, b);
        size_t covered_a = std::min(ca.size(), code.size());
        size_t covered_b = std::min(cb.size(), code.size());
        if (covered_a != covered_b) return covered_a > covered_b;
        return a < b;
    });
    if (result.size() > limit) result.resize(limit);
    return result;
}

NineKeyDecoder::NineKeyDecoder(KeyGrid grid) : grid_(grid), table_(grid) {
    for (const auto &entry : table_.coded_syllables()) {
        if (entry.second.empty()) continue;
        syllables_by_code_[entry.second].push_back(entry.first);
        max_code_length_ = std::max(max_code_length_, entry.second.size());
    }
}

void NineKeyDecoder::ensure_english_index(const Dictionary &english) const {
    if (english_indexed_ == &english) return;
    english_indexed_ = &english;
    english_by_code_.clear();
    english_by_code_.reserve(english.entries().size());
    for (const auto &item : english.entries()) {
        std::string code;
        code.reserve(item.key.size());
        bool valid = true;
        for (char ch : item.key) {
            if (ch >= 'a' && ch <= 'z') {
                char digit = grid_code_of(KeyGrid::NineKey, ch);
                if (!digit) {
                    valid = false;
                    break;
                }
                code.push_back(digit);
            } else {
                valid = false;
                break;
            }
        }
        if (valid && !code.empty()) english_by_code_.emplace_back(code, &item);
    }
    std::sort(english_by_code_.begin(), english_by_code_.end(),
              [](const auto &a, const auto &b) {
                  if (a.first != b.first) return a.first < b.first;
                  return a.second->weight > b.second->weight;
              });
}

std::vector<Candidate> NineKeyDecoder::decode_english(const std::string &digits, const Dictionary &english,
                                                      size_t limit) const {
    std::vector<Candidate> out;
    if (digits.empty() || !english.loaded()) return out;
    ensure_english_index(english);
    auto it = std::lower_bound(english_by_code_.begin(), english_by_code_.end(), digits,
                               [](const auto &entry, const std::string &value) { return entry.first < value; });
    std::vector<const std::pair<std::string, const WordItem *> *> matches;
    for (; it != english_by_code_.end() && starts_with(it->first, digits); ++it) {
        matches.push_back(&*it);
    }
    std::sort(matches.begin(), matches.end(),
              [](const auto *a, const auto *b) { return a->second->weight > b->second->weight; });
    for (const auto *entry : matches) {
        double score = std::log10(static_cast<double>(entry->second->weight) + 1.0) * 0.25 + 0.1;
        out.push_back(Candidate{entry->second->value, entry->second->key, source::kEnglish, "", score,
                                static_cast<int>(digits.size()), true, entry->second->weight, false});
        if (out.size() >= limit) break;
    }
    return out;
}

std::vector<std::string> NineKeyDecoder::spellings_for(const std::string &digits, size_t limit) const {
    return table_.spellings_for(digits, limit);
}

std::vector<Candidate> NineKeyDecoder::decode(const std::string &digits, const Dictionary &dict,
                                              const Dictionary &english, const UserDictionary &user,
                                              const DecodeOptions &options) const {
    std::vector<Candidate> out;
    if (digits.empty()) return out;

    struct Path {
        Segments syllables;
        double prior = 0;
    };
    // Beam search over digit positions. Each complete syllable consumes its
    // letter count worth of grid codes (every letter maps to one grid code).
    struct Node {
        Segments syllables;
        double prior = 0;
    };
    std::vector<std::vector<Node>> beam(digits.size() + 1);
    beam[0].push_back(Node{});
    const size_t kBeam = 24;
    const size_t kSpanBeam = 12;

    // Pre-group complete syllables by their code length for quick matching.
    std::vector<std::pair<std::string, std::string>> coded = table_.coded_syllables();

    for (size_t pos = 0; pos < digits.size(); ++pos) {
        if (beam[pos].empty()) continue;
        auto &current = beam[pos];
        std::sort(current.begin(), current.end(),
                  [](const Node &a, const Node &b) { return a.prior > b.prior; });
        if (current.size() > kBeam) current.resize(kBeam);
        const size_t max_len = std::min(max_code_length_, digits.size() - pos);
        for (size_t len = 1; len <= max_len; ++len) {
            auto found = syllables_by_code_.find(digits.substr(pos, len));
            if (found == syllables_by_code_.end()) continue;
            for (const auto &node : current) {
                for (const auto &syllable : found->second) {
                    double prior =
                        node.prior + std::log10(static_cast<double>(dict.syllable_weight(syllable)) + 1.0) - 6.0;
                    Node next{node.syllables, prior};
                    next.syllables.push_back(syllable);
                    beam[pos + len].push_back(std::move(next));
                }
            }
        }
    }
    // Sort every bucket and keep the top paths.
    for (auto &bucket : beam) {
        std::sort(bucket.begin(), bucket.end(),
                  [](const Node &a, const Node &b) { return a.prior > b.prior; });
        if (bucket.size() > kBeam) bucket.resize(kBeam);
    }

    std::vector<Candidate> collected;

    // Complete paths covering all digits.
    const auto &complete = beam[digits.size()];
    const size_t complete_limit = std::min<size_t>(complete.size(), 6);
    for (size_t i = 0; i < complete_limit; ++i) {
        const auto &path = complete[i].syllables;
        if (path.empty()) continue;
        DecodeOptions opts = options;
        opts.allow_partial = false;
        auto list = decode_readings({path}, "", 0, dict, english, user, opts);
        double bonus = std::max(0.0, std::min(1.5, complete[i].prior * 0.01));
        for (auto &candidate : list) {
            if (candidate.whole) candidate.score += bonus;
            collected.push_back(std::move(candidate));
        }
    }

    // Partial paths: complete syllables covering a prefix plus an unfinished
    // trailing syllable prefix (or just a trailing piece). Only the last few
    // digits can form an unfinished syllable, so earlier positions are skipped.
    std::unordered_set<std::string> seen_prefix_keys;
    for (size_t pos = 0; pos <= digits.size(); ++pos) {
        if (beam[pos].empty()) continue;
        if (pos == digits.size()) continue;
        const size_t remaining_len = digits.size() - pos;
        if (remaining_len > max_code_length_ + 1) continue;
        const std::string remaining = digits.substr(pos);
        const auto &pieces = table_.pieces_for(remaining);
        // Pieces whose code covers the whole remaining run (or is a prefix of
        // a longer code that the user has not finished typing).
        std::vector<std::string> piece_names;
        for (const auto &piece : pieces) {
            if (piece.complete) continue;
            piece_names.push_back(piece.piece);
            if (piece_names.size() >= 4) break;
        }
        // Also complete syllables whose code extends the remaining digits.
        for (const auto &entry : coded) {
            if (starts_with(entry.second, remaining) && entry.second.size() > remaining.size()) {
                piece_names.push_back(entry.first);
                if (piece_names.size() >= 8) break;
            }
        }
        for (size_t i = 0; i < beam[pos].size() && i < 2; ++i) {
            const auto &prefix = beam[pos][i].syllables;
            std::string head_key;
            for (size_t s = 0; s < prefix.size(); ++s) {
                if (s != 0) head_key.push_back('\'');
                head_key += canonical_umlaut(prefix[s]);
            }
            for (const auto &piece : piece_names) {
                std::string prefix_key = head_key.empty() ? piece : head_key + "'" + piece;
                if (!seen_prefix_keys.insert(prefix_key).second) continue;
                auto dict_items = dict.lookup_raw_prefix(prefix_key, 12);
                for (const auto *item : dict_items) {
                    collected.push_back(Candidate{item->value, prefix_key, source::kNineKey, "",
                                                  std::log10(static_cast<double>(item->total_weight()) + 1.0) + 23.2,
                                                  static_cast<int>(digits.size()), true, item->total_weight(), false});
                }
                auto user_items = user.lookup_prefix(prefix_key, 6);
                for (const auto *item : user_items) {
                    collected.push_back(Candidate{item->value, prefix_key, source::kUser, "",
                                                  std::log10(static_cast<double>(item->weight) * 8.0 + 1.0) + 24.0,
                                                  static_cast<int>(digits.size()), true, item->weight, true});
                }
            }
            // Words that exactly match the complete prefix syllables (so the
            // user can commit them and keep typing the rest).
            if (!head_key.empty() && pos < digits.size()) {
                auto exact = dict.lookup(head_key);
                size_t taken = 0;
                for (const auto *item : exact) {
                    collected.push_back(Candidate{item->value, head_key, source::kNineKey, "",
                                                  std::log10(static_cast<double>(item->total_weight()) + 1.0) + 4.0,
                                                  static_cast<int>(pos), false, item->total_weight(), false});
                    if (++taken >= 4) break;
                }
            }
        }
    }

    // Fuzzy variants on complete paths.
    if (options.fuzzy_rules != 0) {
        for (size_t i = 0; i < complete.size() && i < 6; ++i) {
            auto variants = fuzzy_segment_variants(complete[i].syllables, options.fuzzy_rules, 8);
            for (const auto &variant : variants) {
                std::string key;
                for (size_t s = 0; s < variant.size(); ++s) {
                    if (s != 0) key.push_back('\'');
                    key += canonical_umlaut(variant[s]);
                }
                auto exact = dict.lookup(key);
                size_t taken = 0;
                for (const auto *item : exact) {
                    collected.push_back(Candidate{item->value, key, source::kFuzzy, "",
                                                  std::log10(static_cast<double>(item->total_weight()) + 1.0) + 23.0,
                                                  static_cast<int>(digits.size()), true, item->total_weight(), false});
                    if (++taken >= 4) break;
                }
            }
        }
    }

    // English T9 suggestions at the tail.
    if (options.english_enabled && options.nine_key_english) {
        auto english_candidates = decode_english(digits, english, 6);
        for (auto &candidate : english_candidates) collected.push_back(std::move(candidate));
    }

    rank_candidates(collected, options.max_candidates);
    return collected;
}

} // namespace msime
