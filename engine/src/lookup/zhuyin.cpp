#include "msime/lookup/zhuyin.h"

#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <limits>
#include <unordered_set>

namespace msime {

namespace {

double weight_score(int32_t weight) {
    return std::log10(static_cast<double>(std::max(weight, 0)) + 1.0);
}

} // namespace

std::vector<Candidate> decode_zhuyin(const std::string &keys, const ZhuyinParse &parse, const Dictionary &dict,
                                     const UserDictionary &user, const DecodeOptions &options) {
    std::vector<Candidate> out;
    if (keys.empty() || !dict.loaded()) return out;
    const int raw_length = static_cast<int>(keys.size());

    std::unordered_set<std::string> seen;
    auto add = [&](const std::string &text, const std::string &key, const char *source, double score, int consumed,
                   bool whole, int32_t weight, bool is_user) {
        if (text.empty() || !seen.insert(text).second) return;
        out.push_back(Candidate{text, key, source, parse.display(), score, consumed, whole, weight, is_user});
    };

    // Completed syllables joined by a single space form dictionary keys.
    auto join_syllables = [&](size_t count) {
        std::string key;
        for (size_t i = 0; i < count; ++i) {
            if (i != 0) key.push_back(' ');
            key += parse.syllables[i].text;
        }
        return key;
    };

    if (!parse.open.empty()) {
        // Unfinished last syllable: look up by raw key prefix.
        std::string completed = join_syllables(parse.syllables.size());
        std::string prefix = completed.empty() ? parse.open : completed + " " + parse.open;
        auto items = dict.lookup_raw_prefix(prefix, 32);
        for (const auto *item : items) {
            add(item->value, prefix, source::kPrefix, weight_score(item->total_weight()) + 23.2, raw_length, true,
                item->total_weight(), false);
        }
        // The completed syllables themselves can be committed as partial words.
        int consumed = 0;
        for (size_t k = 1; k <= parse.syllables.size(); ++k) {
            consumed += parse.syllables[k - 1].raw_len;
            if (k == parse.syllables.size()) break;
            std::string key = join_syllables(k);
            for (const auto *item : dict.lookup(key)) {
                add(item->value, key, source::kQuanpin, weight_score(item->total_weight()) + 1.2, consumed, false,
                    item->total_weight(), false);
            }
        }
    } else if (!parse.syllables.empty()) {
        const size_t n = parse.syllables.size();
        std::string full_key = join_syllables(n);
        for (const auto *item : dict.lookup(full_key)) {
            add(item->value, full_key, source::kQuanpin, weight_score(item->total_weight()) + 25.0, raw_length, true,
                item->total_weight(), false);
        }
        // User dictionary entries for the same key.
        for (const auto *item : user.lookup(full_key)) {
            double score = std::log10(static_cast<double>(item->weight) * 8.0 + 1.0) + 24.5;
            add(item->value, full_key, source::kUser, score, raw_length, true, item->weight, true);
        }
        // Prefix words: commit the first k syllables and keep typing the rest.
        int consumed = 0;
        for (size_t k = 1; k < n; ++k) {
            consumed += parse.syllables[k - 1].raw_len;
            std::string key = join_syllables(k);
            for (const auto *item : dict.lookup(key)) {
                add(item->value, key, source::kQuanpin, weight_score(item->total_weight()) + 1.2, consumed, false,
                    item->total_weight(), false);
            }
        }
        // Sentence decoding (Viterbi over syllable spans).
        if (n >= 2 && options.sentence_enabled) {
            const double neg_inf = -std::numeric_limits<double>::infinity();
            std::vector<double> dp(n + 1, neg_inf);
            struct Back {
                int prev = -1;
                std::string text;
            };
            std::vector<Back> back(n + 1);
            dp[0] = 0;
            for (size_t i = 0; i < n; ++i) {
                if (dp[i] == neg_inf) continue;
                std::string span_key;
                for (size_t j = i; j < n && j - i < 6; ++j) {
                    if (j != i) span_key.push_back(' ');
                    span_key += parse.syllables[j].text;
                    const auto &items = dict.lookup(span_key);
                    for (size_t k = 0; k < items.size() && k < 2; ++k) {
                        const auto *item = items[k];
                        double chars = static_cast<double>(utf8_char_count(item->value));
                        double word_score = weight_score(item->total_weight()) + 3.0 * std::max(0.0, chars - 1.0) - 3.0;
                        if (chars <= 1.0) word_score -= 2.5;
                        double candidate = dp[i] + word_score;
                        if (candidate > dp[j + 1]) {
                            dp[j + 1] = candidate;
                            back[j + 1] = Back{static_cast<int>(i), item->value};
                        }
                    }
                }
            }
            if (dp[n] != neg_inf) {
                std::vector<std::string> parts;
                int pos = static_cast<int>(n);
                while (pos > 0 && back[pos].prev >= 0) {
                    parts.push_back(back[pos].text);
                    pos = back[pos].prev;
                }
                if (parts.size() >= 2) {
                    std::reverse(parts.begin(), parts.end());
                    std::string text;
                    for (const auto &part : parts) text += part;
                    add(text, full_key, source::kSentence, dp[n] + 2.0, raw_length, true,
                        static_cast<int32_t>(dp[n] * 1000), false);
                }
            }
        }
    }

    if (out.empty()) {
        out.push_back(Candidate{parse.display().empty() ? keys : parse.display(), keys, source::kRaw, "", 0.0,
                                raw_length, true, 0, false});
    }
    return out;
}

} // namespace msime
