#include "msime/lattice.h"

#include "msime/fuzzy.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <limits>
#include <unordered_map>
#include <unordered_set>

namespace msime {

namespace {

struct Segmentation {
    Segments syllables;
    std::vector<int> offsets; // raw char offset after each syllable (inclusive)
};

struct Token {
    std::string text;
    bool initial = false; // true: only the initial part was typed
};

struct Tokenization {
    std::vector<Token> tokens;
    std::vector<int> offsets;
};

double weight_score(int32_t weight) { return std::log10(static_cast<double>(std::max(weight, 0)) + 1.0); }

std::string canonical_join(const Segments &segments) {
    Segments canon;
    canon.reserve(segments.size());
    for (const auto &segment : segments) canon.push_back(canonical_umlaut(segment));
    return join_key(canon);
}

std::vector<Segmentation> segment_input(const std::string &input) {
    std::vector<Segmentation> out;
    if (input.empty()) return out;
    if (input.find('\'') != std::string::npos) {
        // Manual boundaries: each chunk is cut independently.
        std::vector<std::string> chunks = split(input, '\'');
        std::vector<Segmentation> combined = {{}};
        int raw_offset = 0;
        for (size_t ci = 0; ci < chunks.size(); ++ci) {
            const auto &chunk = chunks[ci];
            if (chunk.empty()) {
                ++raw_offset;
                continue;
            }
            auto chunk_segs = enumerate_segmentations(chunk, 8);
            if (chunk_segs.empty()) return {};
            std::vector<Segmentation> next;
            for (const auto &prefix : combined) {
                for (const auto &suffix : chunk_segs) {
                    Segmentation merged = prefix;
                    int offset = raw_offset;
                    for (const auto &syl : suffix) {
                        offset += static_cast<int>(syl.size());
                        merged.syllables.push_back(syl);
                        merged.offsets.push_back(offset);
                    }
                    next.push_back(std::move(merged));
                    if (next.size() >= 16) break;
                }
                if (next.size() >= 16) break;
            }
            combined = std::move(next);
            raw_offset += static_cast<int>(chunk.size()) + 1;
        }
        return combined;
    }
    auto segmentations = enumerate_segmentations(input, 24);
    for (const auto &syllables : segmentations) {
        Segmentation seg;
        seg.syllables = syllables;
        int offset = 0;
        for (const auto &syl : syllables) {
            offset += static_cast<int>(syl.size());
            seg.offsets.push_back(offset);
        }
        out.push_back(std::move(seg));
    }
    return out;
}

std::vector<Tokenization> tokenize_for_jianpin(const std::string &input) {
    std::vector<Tokenization> results;
    Tokenization current;
    int visits = 0;
    auto dfs = [&](auto &&self, size_t pos, int raw_offset) -> void {
        if (results.size() >= 48 || ++visits > 20000) return;
        if (pos == input.size()) {
            bool has_initial = false;
            for (const auto &token : current.tokens) has_initial = has_initial || token.initial;
            if (has_initial && !current.tokens.empty()) results.push_back(current);
            return;
        }
        // Longest pieces first.
        for (size_t len = std::min<size_t>(6, input.size() - pos); len >= 1; --len) {
            std::string piece = input.substr(pos, len);
            if (len == 1 && is_ascii_letter(piece[0])) {
                // Single letter can be a complete syllable (a/e/o) or an initial.
                if (is_complete_syllable(piece)) {
                    current.tokens.push_back({piece, false});
                    current.offsets.push_back(raw_offset + 1);
                    self(self, pos + 1, raw_offset + 1);
                    current.tokens.pop_back();
                    current.offsets.pop_back();
                }
                if (piece[0] != 'i' && piece[0] != 'u' && piece[0] != 'v') {
                    current.tokens.push_back({piece, true});
                    current.offsets.push_back(raw_offset + 1);
                    self(self, pos + 1, raw_offset + 1);
                    current.tokens.pop_back();
                    current.offsets.pop_back();
                }
                continue;
            }
            if ((piece == "zh" || piece == "ch" || piece == "sh")) {
                // Could also be a complete syllable? no. Treat as initial token.
                current.tokens.push_back({piece, true});
                current.offsets.push_back(raw_offset + 2);
                self(self, pos + 2, raw_offset + 2);
                current.tokens.pop_back();
                current.offsets.pop_back();
                continue;
            }
            if (is_complete_syllable(piece)) {
                current.tokens.push_back({piece, false});
                current.offsets.push_back(raw_offset + static_cast<int>(piece.size()));
                self(self, pos + len, raw_offset + static_cast<int>(piece.size()));
                current.tokens.pop_back();
                current.offsets.pop_back();
            }
        }
    };
    dfs(dfs, 0, 0);
    // Prefer tokenizations with fewer tokens, keep deterministic order.
    std::sort(results.begin(), results.end(), [](const Tokenization &a, const Tokenization &b) {
        if (a.tokens.size() != b.tokens.size()) return a.tokens.size() < b.tokens.size();
        return false;
    });
    std::vector<Tokenization> unique;
    for (auto &t : results) {
        bool dup = false;
        for (const auto &u : unique) {
            if (u.tokens.size() != t.tokens.size()) continue;
            bool same = true;
            for (size_t i = 0; i < t.tokens.size(); ++i) {
                if (u.tokens[i].text != t.tokens[i].text || u.tokens[i].initial != t.tokens[i].initial) {
                    same = false;
                    break;
                }
            }
            if (same) {
                dup = true;
                break;
            }
        }
        if (!dup) unique.push_back(std::move(t));
        if (unique.size() >= 24) break;
    }
    return unique;
}

bool word_matches_tokens(const std::string &key, const Tokenization &t) {
    Segments segs = split_key(key);
    if (segs.size() != t.tokens.size()) return false;
    for (size_t i = 0; i < segs.size(); ++i) {
        const auto &token = t.tokens[i];
        const auto &seg = segs[i];
        if (seg.empty()) return false;
        if (!token.initial) {
            if (seg != canonical_umlaut(token.text)) return false;
        } else if (token.text.size() == 1) {
            if (seg[0] != token.text[0]) return false;
        } else {
            if (!starts_with(seg, token.text)) return false;
        }
    }
    return true;
}

struct CandidateSink {
    std::vector<Candidate> &out;
    std::unordered_map<std::string, size_t> index;

    void add(Candidate candidate) {
        auto found = index.find(candidate.text);
        if (found != index.end()) {
            Candidate &existing = out[found->second];
            if (candidate.score > existing.score) existing = std::move(candidate);
            return;
        }
        index[candidate.text] = out.size();
        out.push_back(std::move(candidate));
    }
};

std::string annotation_for_key(const std::string &key) {
    if (key.size() > 12) return {};
    std::string out;
    out.reserve(key.size());
    for (char ch : key) {
        if (ch != '\'') out.push_back(ch);
    }
    return out;
}

void add_dict_matches(CandidateSink &sink, const std::vector<const WordItem *> &items, const std::string &key,
                      const std::string &source_name, double base_bonus, int consumed, bool whole, size_t limit) {
    size_t count = 0;
    const std::string annotation = annotation_for_key(key);
    for (const auto *item : items) {
        sink.add(Candidate{item->value, key, source_name, annotation,
                           weight_score(item->total_weight()) + base_bonus, consumed, whole,
                           item->total_weight(), false});
        if (++count >= limit) break;
    }
}

void add_user_matches(CandidateSink &sink, const std::vector<const UserWord *> &items, const std::string &key,
                      int consumed, bool whole, size_t limit) {
    size_t count = 0;
    for (const auto *item : items) {
        double score = std::log10(static_cast<double>(item->weight) * 8.0 + 1.0) + 4.5 + (whole ? 20.0 : 0.0);
        sink.add(Candidate{item->value, key, source::kUser, "", score, consumed, whole, item->weight, true});
        if (++count >= limit) break;
    }
}

void add_prefix_candidates(CandidateSink &sink, const std::string &prefix_key, int consumed, bool whole,
                           const Dictionary &dict, const UserDictionary &user, const std::string &source_name,
                           double base_bonus, size_t limit) {
    auto dict_items = dict.lookup_raw_prefix(prefix_key, limit);
    add_dict_matches(sink, dict_items, prefix_key, source_name, base_bonus + (whole ? 2.0 : 0.0), consumed, whole,
                     limit);
    auto user_items = user.lookup_prefix(prefix_key, limit);
    add_user_matches(sink, user_items, prefix_key, consumed, whole, limit);
}

// Viterbi sentence decoding over one syllable segmentation.
void add_sentence_candidates(CandidateSink &sink, const Segmentation &seg, int raw_length, const Dictionary &dict,
                             const UserDictionary &user, double whole_bonus) {
    const size_t n = seg.syllables.size();
    if (n < 2) return;
    const double neg_inf = -std::numeric_limits<double>::infinity();
    std::vector<double> dp(n + 1, neg_inf);
    struct Back {
        int prev = -1;
        std::string text;
        std::string key;
        int32_t weight = 0;
    };
    std::vector<Back> back(n + 1);
    dp[0] = 0;
    for (size_t i = 0; i < n; ++i) {
        if (dp[i] == neg_inf) continue;
        Segments span;
        for (size_t j = i; j < n && j - i < 6; ++j) {
            span.push_back(canonical_umlaut(seg.syllables[j]));
            std::string key = join_key(span);
            const auto &dict_items = dict.lookup(key);
            const auto &user_items = user.lookup(key);
            auto consider = [&](const std::string &text, int32_t weight, bool is_user) {
                double chars = static_cast<double>(utf8_char_count(text));
                // Word weights are stored per length scale (single chars dominate
                // by 1-2 orders of magnitude), so multi-character words get a
                // strong per-extra-character bonus to make sentence segmentation
                // prefer real words over strings of frequent single characters.
                // Word weights scale with word length (single chars carry far more
                // mass than multi-char words), so longer words get a per-character
                // bonus; a per-word penalty keeps rare long words from beating two
                // common shorter ones, and single chars pay an extra uncertainty cost.
                double word_score = weight_score(weight) + 3.0 * std::max(0.0, chars - 1.0) - 4.0;
                if (chars <= 1.0) word_score -= 2.5;
                if (is_user) word_score += 1.5;
                double candidate = dp[i] + word_score;
                if (candidate > dp[j + 1]) {
                    dp[j + 1] = candidate;
                    back[j + 1] = Back{static_cast<int>(i), text, key, weight};
                }
            };
            size_t limit = j == i ? 2 : 2;
            for (size_t k = 0; k < dict_items.size() && k < limit; ++k) {
                consider(dict_items[k]->value, dict_items[k]->total_weight(), false);
            }
            for (size_t k = 0; k < user_items.size() && k < limit; ++k) {
                consider(user_items[k]->value, user_items[k]->weight * 8, true);
            }
        }
    }
    if (dp[n] == neg_inf) return;
    std::vector<std::string> parts;
    std::vector<std::string> keys;
    int pos = static_cast<int>(n);
    while (pos > 0 && back[pos].prev >= 0) {
        parts.push_back(back[pos].text);
        keys.push_back(back[pos].key);
        pos = back[pos].prev;
    }
    if (parts.size() < 2) return;
    std::reverse(parts.begin(), parts.end());
    std::reverse(keys.begin(), keys.end());
    std::string text;
    for (const auto &part : parts) text += part;
    std::string key = join_key(seg.syllables);
    sink.add(Candidate{text, key, source::kSentence, "", dp[n] + whole_bonus, raw_length, true,
                       static_cast<int32_t>(dp[n] * 1000), false});
}

void add_english_candidates(CandidateSink &sink, const std::string &input, int raw_length, const Dictionary &english,
                            const DecodeOptions &options, bool whole) {
    if (!options.english_enabled || !english.loaded() || input.empty()) return;
    for (char ch : input) {
        if (!is_ascii_letter(ch)) return;
    }
    std::string lower = to_lower_ascii(input);
    auto items = english.lookup_raw_prefix(lower, 8);
    for (const auto *item : items) {
        double score = weight_score(item->weight) * 0.25 + 0.2;
        sink.add(Candidate{item->value, item->key, source::kEnglish, "", score, raw_length, whole, item->weight,
                           false});
    }
}

void add_exact_and_fuzzy(CandidateSink &sink, const Segmentation &seg, int raw_length, const Dictionary &dict,
                         const UserDictionary &user, const DecodeOptions &options) {
    std::string key = canonical_join(seg.syllables);
    add_dict_matches(sink, dict.lookup(key), key, source::kQuanpin, 25.0, raw_length, true, 24);
    add_user_matches(sink, user.lookup(key), key, raw_length, true, 16);

    if (options.fuzzy_rules != 0) {
        auto variants = fuzzy_segment_variants(seg.syllables, options.fuzzy_rules, 16);
        for (const auto &variant : variants) {
            std::string variant_key = canonical_join(variant);
            if (variant_key == key) continue;
            add_dict_matches(sink, dict.lookup(variant_key), variant_key, source::kFuzzy, 23.0, raw_length, true, 8);
        }
    }
}

void add_partial_word_candidates(CandidateSink &sink, const Segmentation &seg, const Dictionary &dict,
                                 const UserDictionary &user) {
    const size_t n = seg.syllables.size();
    for (size_t k = 1; k < n; ++k) {
        Segments prefix(seg.syllables.begin(), seg.syllables.begin() + k);
        std::string key = canonical_join(prefix);
        int consumed = seg.offsets[k - 1];
        add_dict_matches(sink, dict.lookup(key), key, source::kQuanpin, 1.2, consumed, false, 6);
        add_user_matches(sink, user.lookup(key), key, consumed, false, 4);
    }
}

void add_prefix_completion(CandidateSink &sink, const Segmentation &seg, int raw_length, const Dictionary &dict,
                           const DecodeOptions &options) {
    if (!options.prefix_completion_enabled) return;
    // Long-word prefix completion: for 3+ syllable inputs, offer the most likely
    // longer words starting with the typed reading (e.g. zhonghuarenmin ->
    // 中华人民共和国). The session places these right after the top candidate.
    if (seg.syllables.size() < 3) return;
    std::string key = canonical_join(seg.syllables);
    const size_t base_syllables = split_key(key).size();
    auto longer = dict.lookup_prefix(key, 24);
    // Prefer the shortest continuation (the word just one syllable longer),
    // then the heaviest.
    std::sort(longer.begin(), longer.end(), [&](const WordItem *a, const WordItem *b) {
        size_t sa = split_key(a->key).size();
        size_t sb = split_key(b->key).size();
        if (sa != sb) return sa < sb;
        if (a->weight != b->weight) return a->weight > b->weight;
        return a->value < b->value;
    });
    size_t added = 0;
    for (const auto *item : longer) {
        if (item->key == key) continue;
        if (split_key(item->key).size() <= base_syllables) continue;
        sink.add(Candidate{item->value, item->key, source::kCompletion, annotation_for_key(item->key),
                           weight_score(item->weight) + 24.5, raw_length, true, item->weight, false});
        if (++added >= 2) break;
    }
}

} // namespace

void rank_candidates(std::vector<Candidate> &candidates, size_t limit) {
    // Candidates covering the whole input come first; partial-prefix candidates
    // (which leave the remainder in the composition) follow.
    std::stable_sort(candidates.begin(), candidates.end(), [](const Candidate &a, const Candidate &b) {
        if (a.whole != b.whole) return a.whole > b.whole;
        if (a.score != b.score) return a.score > b.score;
        if (a.weight != b.weight) return a.weight > b.weight;
        return a.text < b.text;
    });
    std::vector<Candidate> deduped;
    std::unordered_set<std::string> seen;
    deduped.reserve(std::min(candidates.size(), limit));
    for (auto &candidate : candidates) {
        if (!seen.insert(candidate.text).second) continue;
        deduped.push_back(std::move(candidate));
        if (deduped.size() >= limit) break;
    }
    candidates = std::move(deduped);
}

std::vector<Candidate> decode_quanpin(const std::string &input, const Dictionary &dict, const Dictionary &english,
                                      const UserDictionary &user, const DecodeOptions &options) {
    std::vector<Candidate> out;
    if (input.empty()) return out;
    CandidateSink sink{out, {}};

    const int raw_length = static_cast<int>(input.size());
    auto segmentations = segment_input(input);

    if (!segmentations.empty()) {
        for (const auto &seg : segmentations) {
            add_exact_and_fuzzy(sink, seg, raw_length, dict, user, options);
            add_partial_word_candidates(sink, seg, dict, user);
            if (options.sentence_enabled) add_sentence_candidates(sink, seg, raw_length, dict, user, 2.0);
            add_prefix_completion(sink, seg, raw_length, dict, options);
        }
    }

    // Mixed jianpin / full-pinyin tokenizations.
    if (options.jianpin_enabled) {
        auto tokenizations = tokenize_for_jianpin(input);
        for (const auto &tokenization : tokenizations) {
            std::string jp;
            for (const auto &token : tokenization.tokens) jp.push_back(token.text[0]);
            if (jp.empty()) continue;
            const auto &items = dict.lookup_jp(jp);
            size_t taken = 0;
            for (const auto *item : items) {
                if (!word_matches_tokens(item->key, tokenization)) continue;
                sink.add(Candidate{item->value, item->key, source::kJianpin, "", weight_score(item->total_weight()) + 21.0,
                                   raw_length, true, item->total_weight(), false});
                if (++taken >= 16) break;
            }
            const auto &user_items = user.lookup_jp(jp);
            size_t user_taken = 0;
            for (const auto *item : user_items) {
                if (!word_matches_tokens(item->key, tokenization)) continue;
                double score = std::log10(static_cast<double>(item->weight) * 8.0 + 1.0) + 24.0;
                sink.add(Candidate{item->value, item->key, source::kUser, "", score, raw_length, true, item->weight,
                                   true});
                if (++user_taken >= 8) break;
            }
        }
    }

    // Partial input: complete head syllables + unfinished trailing syllable.
    if (options.allow_partial && segmentations.empty()) {
        std::string tail;
        Segments head = split_partial_input(input, &tail);
        if (!tail.empty()) {
            std::string head_key = canonical_join(head);
            std::string prefix = head_key.empty() ? tail : head_key + "'" + tail;
            add_prefix_candidates(sink, prefix, raw_length, true, dict, user, source::kPrefix, 23.2, 24);
            // Fuzzy variants of the completed head.
            if (options.fuzzy_rules != 0 && !head.empty()) {
                auto variants = fuzzy_segment_variants(head, options.fuzzy_rules, 8);
                for (const auto &variant : variants) {
                    std::string vkey = canonical_join(variant);
                    if (vkey == head_key) continue;
                    add_prefix_candidates(sink, vkey + "'" + tail, raw_length, true, dict, user, source::kFuzzy, 21.5, 8);
                }
            }
            if (!head.empty()) {
                int head_raw = 0;
                for (const auto &syl : head) head_raw += static_cast<int>(syl.size());
                add_dict_matches(sink, dict.lookup(head_key), head_key, source::kQuanpin, 3.0, head_raw, false, 8);
                add_user_matches(sink, user.lookup(head_key), head_key, head_raw, false, 4);
            }
        }
    }

    // Raw fallback: the literal input can always be committed.
    if (out.empty()) {
        sink.add(Candidate{input, input, source::kRaw, "", 0.0, raw_length, true, 0, false});
    }

    // English suggestions (appended; ranked lower than Chinese candidates).
    if (input.find('\'') == std::string::npos) {
        add_english_candidates(sink, input, raw_length, english, options, true);
    }

    rank_candidates(out, options.max_candidates);
    return out;
}

std::vector<Candidate> decode_readings(const std::vector<std::vector<std::string>> &readings,
                                       const std::string &partial_tail, int units_per_syllable,
                                       const Dictionary &dict, const Dictionary &english, const UserDictionary &user,
                                       const DecodeOptions &options) {
    std::vector<Candidate> out;
    CandidateSink sink{out, {}};
    bool any_reading = false;

    for (const auto &reading : readings) {
        if (reading.empty()) continue;
        any_reading = true;
        Segmentation seg;
        seg.syllables = reading;
        int offset = 0;
        for (const auto &syl : reading) {
            offset += units_per_syllable > 0 ? units_per_syllable : static_cast<int>(syl.size());
            seg.offsets.push_back(offset);
        }
        const int raw_length = offset + static_cast<int>(partial_tail.size());
        if (partial_tail.empty()) {
            add_exact_and_fuzzy(sink, seg, raw_length, dict, user, options);
            add_partial_word_candidates(sink, seg, dict, user);
            if (options.sentence_enabled) add_sentence_candidates(sink, seg, raw_length, dict, user, 2.0);
            add_prefix_completion(sink, seg, raw_length, dict, options);
        } else {
            // Unfinished last syllable: lookup by raw key prefix.
            std::string head_key = canonical_join(reading);
            std::string prefix = head_key + "'" + partial_tail;
            add_prefix_candidates(sink, prefix, raw_length, true, dict, user, source::kPrefix, 23.2, 24);
            if (!options.fuzzy_rules) {
                // nothing extra
            }
            add_dict_matches(sink, dict.lookup(head_key), head_key, source::kQuanpin, 3.0, offset, false, 8);
            add_user_matches(sink, user.lookup(head_key), head_key, offset, false, 4);
        }
    }

    if (!any_reading && !partial_tail.empty()) {
        // Single key typed: look up by that key as an initial.
        add_prefix_candidates(sink, partial_tail, static_cast<int>(partial_tail.size()), true, dict, user,
                              source::kPrefix, 23.2, 24);
    }

    if (out.empty()) {
        std::string raw;
        for (const auto &reading : readings) {
            for (const auto &syl : reading) raw += syl;
        }
        raw += partial_tail;
        if (!raw.empty()) {
            sink.add(Candidate{raw, raw, source::kRaw, "", 0.0, static_cast<int>(raw.size()), true, 0, false});
        }
    }

    rank_candidates(out, options.max_candidates);
    return out;
}

} // namespace msime
