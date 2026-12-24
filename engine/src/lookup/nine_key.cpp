#include "msime/lookup/nine_key.h"

#include "msime/lookup/fuzzy.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <unordered_set>

namespace msime {

NineKeyDecoder::NineKeyDecoder(KeyGrid grid) : grid_(grid), table_(grid) {
    for (const auto &entry : table_.coded_syllables()) {
        if (entry.second.empty()) continue;
        syllables_by_code_[entry.second].push_back(entry.first);
        max_code_length_ = std::max(max_code_length_, entry.second.size());
    }
}

std::vector<std::string> NineKeyDecoder::spellings_for(const std::string &digits, size_t limit) const {
    return table_.spellings_for(digits, limit);
}

std::vector<CandidateGroup> NineKeyDecoder::decode_unranked(const std::string &digits, const Dictionary &dict,
                                                            const UserDictionary &user,
                                                            const DecodeOptions &options) const {
    std::vector<CandidateGroup> groups;
    if (digits.empty()) return groups;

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

    // Pre-group complete syllables by their code length for quick matching.
    std::vector<std::pair<std::string, std::string>> coded = table_.coded_syllables();

    for (size_t pos = 0; pos < digits.size(); ++pos) {
        if (beam[pos].empty()) continue;
        auto &current = beam[pos];
        std::sort(current.begin(), current.end(), [](const Node &a, const Node &b) { return a.prior > b.prior; });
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
        std::sort(bucket.begin(), bucket.end(), [](const Node &a, const Node &b) { return a.prior > b.prior; });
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
        auto list = decode_readings({path}, "", 0, dict, user, opts);
        double bonus = std::max(0.0, std::min(1.5, complete[i].prior * 0.01));
        groups.push_back(CandidateGroup{std::move(list), bonus, true});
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

    groups.push_back(CandidateGroup{std::move(collected), 0.0, false});
    return groups;
}

} // namespace msime
