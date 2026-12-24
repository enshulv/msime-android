#include "msime/session.h"

#include "msime/fuzzy.h"
#include "msime/japanese.h"
#include "msime/zhuyin.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>

namespace msime {

namespace {
const Dictionary &empty_dictionary() {
    static const Dictionary empty;
    return empty;
}
} // namespace

Session::Session() = default;

void Session::set_options(const SessionOptions &options) {
    options_ = options;
    if (!nine_key_ || nine_key_grid_ != options.grid) {
        nine_key_ = std::make_unique<NineKeyDecoder>(options.grid);
        nine_key_grid_ = options.grid;
    }
}

void Session::set_scheme(InputScheme scheme) {
    options_.scheme = scheme;
    clear_composition();
}

void Session::set_grid(KeyGrid grid) {
    options_.grid = grid;
    nine_key_ = std::make_unique<NineKeyDecoder>(grid);
    nine_key_grid_ = grid;
    refresh();
}

DecodeOptions Session::decode_options() const {
    DecodeOptions opts;
    opts.fuzzy_rules = options_.fuzzy_rules;
    opts.jianpin_enabled = options_.jianpin_enabled;
    opts.sentence_enabled = options_.sentence_enabled;
    opts.prefix_completion_enabled = options_.prefix_completion_enabled;
    opts.english_enabled = options_.english_enabled;
    opts.nine_key_english = options_.nine_key_english;
    opts.max_candidates = 96;
    return opts;
}

std::string Session::preedit() const {
    if (raw_.empty()) return {};
    if (options_.mode == InputMode::English) return display_raw_.empty() ? raw_ : display_raw_;
    if (options_.mode == InputMode::Japanese) {
        RomajiResult converted = romaji_to_hiragana(raw_);
        return converted.kana + converted.pending;
    }
    switch (options_.scheme) {
        case InputScheme::NineKey:
            return raw_;
        case InputScheme::Shuangpin:
            if (helpcode_active_) {
                std::string base = raw_;
                if (base.size() >= active_helpcode_.size()) base.resize(base.size() - active_helpcode_.size());
                return base + to_upper_ascii(active_helpcode_);
            }
            return raw_;
        case InputScheme::Wubi:
            return raw_;
        case InputScheme::Zhuyin:
            return parse_dachen(raw_).display();
        case InputScheme::Quanpin: {
            // Show syllable boundaries for complete input.
            std::string base = raw_;
            if (helpcode_active_ && base.size() >= active_helpcode_.size()) {
                base = base.substr(0, base.size() - active_helpcode_.size());
            }
            auto segs = enumerate_segmentations(base, 1);
            std::string shown = !segs.empty() ? join_key(segs.front(), ' ') : base;
            if (helpcode_active_) shown += to_upper_ascii(active_helpcode_);
            return shown;
        }
    }
    return raw_;
}

bool Session::input_letter(char letter) {
    const bool is_letter = is_ascii_letter(letter);
    // Zhuyin (Dachen) accepts phonetic keys: letters, digits, , . / ; -
    if (options_.scheme == InputScheme::Zhuyin && options_.mode == InputMode::Chinese) {
        const bool dachen_key = is_letter || is_ascii_digit(letter) ||
                                std::string(",./;-").find(letter) != std::string::npos;
        if (!dachen_key) return false;
        display_raw_.push_back(letter);
        raw_.push_back(static_cast<char>(std::tolower(static_cast<unsigned char>(letter))));
        refresh();
        return true;
    }
    if (letter == '\'' && options_.scheme == InputScheme::Shuangpin) return false;
    // v mode accepts an arithmetic expression after the leading 'v'.
    const bool v_expression = options_.v_mode_enabled && options_.scheme != InputScheme::NineKey &&
                              !raw_.empty() && raw_[0] == 'v' && options_.mode == InputMode::Chinese &&
                              (is_ascii_digit(letter) || std::string("+-*/%^().").find(letter) != std::string::npos);
    if (!is_letter && !v_expression && !(letter == '\'' && options_.scheme == InputScheme::Quanpin) &&
        !(letter == ';' && options_.scheme == InputScheme::Shuangpin)) {
        return false;
    }
    if (options_.mode == InputMode::English || options_.mode == InputMode::Japanese) {
        if (options_.mode == InputMode::Japanese && !(is_letter || letter == '-' || letter == '\'')) return false;
        display_raw_.push_back(letter);
        raw_.push_back(static_cast<char>(std::tolower(static_cast<unsigned char>(letter))));
        refresh();
        return true;
    }
    display_raw_.push_back(letter);
    raw_.push_back(static_cast<char>(std::tolower(static_cast<unsigned char>(letter))));
    refresh();
    return true;
}

bool Session::input_digit(char digit) {
    if (!is_ascii_digit(digit)) return false;
    if (options_.mode == InputMode::English) return false;
    if (options_.scheme == InputScheme::Zhuyin) {
        display_raw_.push_back(digit);
        raw_.push_back(digit);
        refresh();
        return true;
    }
    if (options_.scheme != InputScheme::NineKey) return false;
    if (raw_.size() >= 48) return false;
    raw_.push_back(digit);
    display_raw_.push_back(digit);
    refresh();
    return true;
}

void Session::set_raw(const std::string &raw) {
    display_raw_ = raw;
    raw_ = to_lower_ascii(raw);
    refresh();
}

bool Session::backspace() {
    if (raw_.empty()) return false;
    raw_.pop_back();
    if (!display_raw_.empty()) display_raw_.pop_back();
    refresh();
    return true;
}

void Session::clear_composition() {
    raw_.clear();
    display_raw_.clear();
    active_helpcode_.clear();
    helpcode_active_ = false;
    candidates_.clear();
}

std::string Session::take_raw() {
    std::string text = display_raw_.empty() ? raw_ : display_raw_;
    clear_composition();
    return text;
}

void Session::refresh() {
    candidates_.clear();
    if (raw_.empty()) return;

    // ----- Japanese romaji mode -----
    if (options_.mode == InputMode::Japanese) {
        RomajiResult converted = romaji_to_hiragana(raw_);
        if (!converted.kana.empty()) {
            candidates_.push_back(Candidate{converted.kana, raw_, source::kQuanpin, "平假名", 100.0,
                                            static_cast<int>(raw_.size()), true, 0, false});
            candidates_.push_back(Candidate{hiragana_to_katakana(converted.kana), raw_, source::kQuanpin, "片假名",
                                            90.0, static_cast<int>(raw_.size()), true, 0, false});
        }
        if (!converted.pending.empty()) {
            candidates_.push_back(Candidate{converted.kana + converted.pending, raw_, source::kRaw, "罗马音", 50.0,
                                            static_cast<int>(raw_.size()), true, 0, false});
        }
        if (candidates_.empty()) {
            candidates_.push_back(Candidate{raw_, raw_, source::kRaw, "", 0.0, static_cast<int>(raw_.size()), true, 0,
                                            false});
        }
        return;
    }

    // ----- English mode -----
    if (options_.mode == InputMode::English) {
        if (english_ && english_->loaded()) {
            auto items = english_->lookup_raw_prefix(raw_, 16);
            for (const auto *item : items) {
                double score = std::log10(static_cast<double>(item->weight) + 1.0);
                candidates_.push_back(Candidate{item->value, item->key, source::kEnglish, "", score,
                                                static_cast<int>(raw_.size()), true, item->weight, false});
            }
        }
        if (candidates_.empty()) {
            candidates_.push_back(Candidate{raw_, raw_, source::kRaw, "", 0.0, static_cast<int>(raw_.size()), true, 0,
                                            false});
        }
        return;
    }

    // ----- v mode -----
    if (options_.v_mode_enabled && options_.scheme != InputScheme::NineKey && raw_.size() >= 2 && raw_[0] == 'v') {
        auto v_candidates = query_v_mode(raw_.substr(1));
        if (!v_candidates.empty()) {
            int index = 0;
            for (const auto &item : v_candidates) {
                candidates_.push_back(Candidate{item.text, raw_, source::kVMode, item.annotation,
                                                100.0 - index * 0.1, static_cast<int>(raw_.size()), true, 0, false});
                ++index;
            }
            return;
        }
    }

    // ----- shape-code (辅助码) detection: trailing uppercase letters after a complete pinyin -----
    std::string pinyin_raw = raw_;
    active_helpcode_.clear();
    helpcode_active_ = false;
    if (options_.helpcode_enabled && helpcode_ && helpcode_->loaded() && !display_raw_.empty() &&
        (options_.scheme == InputScheme::Quanpin || options_.scheme == InputScheme::Shuangpin)) {
        const size_t n = display_raw_.size();
        size_t upper = 0;
        while (upper < 2 && upper < n) {
            const char ch = display_raw_[n - 1 - upper];
            if (ch >= 'A' && ch <= 'Z') ++upper;
            else break;
        }
        if (upper > 0 && upper < n) {
            std::string pinyin_part = raw_.substr(0, n - upper);
            bool complete = false;
            if (!pinyin_part.empty()) {
                if (options_.scheme == InputScheme::Quanpin) {
                    complete = is_complete_pinyin_input(pinyin_part);
                } else {
                    auto decoded = shuangpin_decode(shuangpin_profile(options_.shuangpin), pinyin_part);
                    complete = decoded.complete && !decoded.readings.empty() && !decoded.readings.front().empty();
                }
            }
            if (complete) {
                pinyin_raw = pinyin_part;
                active_helpcode_ = to_lower_ascii(display_raw_.substr(n - upper));
                helpcode_active_ = true;
            }
        }
    }

    // ----- main decode -----
    const DecodeOptions opts = decode_options();
    std::vector<Candidate> main_candidates;
    if (options_.scheme == InputScheme::Wubi) {
        bool wubi_letters = !raw_.empty() &&
                            raw_.find_first_not_of("abcdefghijklmnopqrstuvwxyz") == std::string::npos;
        if (wubi_ && wubi_->loaded() && wubi_letters) {
            const int raw_length = static_cast<int>(raw_.size());
            const auto &exact = wubi_->lookup(raw_);
            for (const auto *item : exact) {
                double score = std::log10(static_cast<double>(item->weight) + 1.0) + 25.0;
                main_candidates.push_back(Candidate{item->value, item->key, source::kQuanpin, "五笔", score, raw_length,
                                                    true, item->weight, false});
            }
            auto prefix = wubi_->lookup_raw_prefix(raw_, 48);
            for (const auto *item : prefix) {
                if (item->key == raw_) continue;
                double score = std::log10(static_cast<double>(item->weight) + 1.0) + 23.0;
                main_candidates.push_back(Candidate{item->value, item->key, source::kPrefix, "五笔", score, raw_length,
                                                    true, item->weight, false});
            }
            if (main_candidates.empty()) {
                main_candidates.push_back(Candidate{display_raw_.empty() ? raw_ : display_raw_, raw_, source::kRaw, "",
                                                    0.0, raw_length, true, 0, false});
            }
        }
    } else if (options_.scheme == InputScheme::Quanpin) {
        if (dict_) {
            main_candidates = decode_quanpin(pinyin_raw, *dict_, english_ ? *english_ : empty_dictionary(), *user_, opts);
        }
    } else if (options_.scheme == InputScheme::Shuangpin) {
        const ShuangpinProfile &profile = shuangpin_profile(options_.shuangpin);
        ShuangpinDecode decoded = shuangpin_decode(profile, pinyin_raw);
        if (!decoded.readings.empty() && dict_) {
            main_candidates = decode_readings(decoded.readings, decoded.partial_key, 2, *dict_,
                                              english_ ? *english_ : empty_dictionary(), *user_, opts);
        } else if (!decoded.partial_key.empty() && dict_) {
            main_candidates = decode_readings({}, decoded.partial_key, 2, *dict_,
                                              english_ ? *english_ : empty_dictionary(), *user_, opts);
        }
    } else if (options_.scheme == InputScheme::Zhuyin) {
        if (zhuyin_ && zhuyin_->loaded()) {
            main_candidates = decode_zhuyin(raw_, *zhuyin_, *user_, opts);
        }
    } else { // NineKey
        if (!nine_key_ || nine_key_grid_ != options_.grid) {
            nine_key_ = std::make_unique<NineKeyDecoder>(options_.grid);
            nine_key_grid_ = options_.grid;
        }
        if (dict_) {
            main_candidates = nine_key_->decode(raw_, *dict_, english_ ? *english_ : empty_dictionary(), *user_, opts);
        }
    }

    // ----- apply shape-code (辅助码) boost / strict filter -----
    if (helpcode_active_ && helpcode_ && !active_helpcode_.empty() && !main_candidates.empty()) {
        std::vector<Candidate> adjusted;
        adjusted.reserve(main_candidates.size());
        for (auto &candidate : main_candidates) {
            if (candidate.text.empty()) continue;
            std::u32string cps = utf8_to_utf32(candidate.text);
            if (cps.empty()) continue;
            std::string first = utf32_to_utf8(std::u32string(1, cps.front()));
            std::string last = utf32_to_utf8(std::u32string(1, cps.back()));
            const std::string &first_code = helpcode_->code_of(first);
            const std::string &last_code = helpcode_->code_of(last);
            if (active_helpcode_.size() == 1) {
                // Single code: boost matches (any position for single chars,
                // first char's first code or last char's first code for phrases).
                const char hc = active_helpcode_[0];
                bool matched = false;
                if (cps.size() == 1) {
                    matched = first_code.find(hc) != std::string::npos;
                } else {
                    matched = (!first_code.empty() && first_code[0] == hc) ||
                              (!last_code.empty() && last_code[0] == hc);
                }
                if (matched) {
                    candidate.score += 100.0;
                    candidate.annotation = candidate.annotation.empty() ? "辅" : candidate.annotation + " 辅";
                }
                adjusted.push_back(std::move(candidate));
            } else {
                // Double code: strict filter.
                bool matched = false;
                if (cps.size() == 1) {
                    matched = first_code.size() >= 2 && first_code[0] == active_helpcode_[0] &&
                              first_code[1] == active_helpcode_[1];
                } else {
                    matched = !first_code.empty() && !last_code.empty() && first_code[0] == active_helpcode_[0] &&
                              last_code[0] == active_helpcode_[1];
                }
                if (matched) {
                    candidate.score += 100.0;
                    candidate.annotation = candidate.annotation.empty() ? "辅" : candidate.annotation + " 辅";
                    adjusted.push_back(std::move(candidate));
                }
            }
        }
        if (!adjusted.empty()) main_candidates = std::move(adjusted);
    }

    // ----- place prefix-completion candidates right after the top candidate -----
    {
        std::vector<Candidate> completions;
        std::vector<Candidate> rest;
        for (auto &candidate : main_candidates) {
            if (candidate.source == source::kCompletion) completions.push_back(std::move(candidate));
            else rest.push_back(std::move(candidate));
        }
        if (completions.empty()) {
            main_candidates = std::move(rest);
        } else {
            rank_candidates(rest, 128);
            // Completions follow the top candidate; scores are nudged just
            // below it so the later rank_candidates() pass keeps the order.
            const double top_score = rest.empty() ? 0.0 : rest.front().score;
            for (size_t i = 0; i < completions.size(); ++i) {
                completions[i].score = top_score - 0.001 * static_cast<double>(i + 1);
            }
            std::vector<Candidate> ordered;
            ordered.reserve(rest.size() + completions.size());
            size_t insert_at = rest.empty() ? 0 : 1;
            for (size_t i = 0; i < rest.size(); ++i) {
                if (i == insert_at) {
                    for (auto &c : completions) ordered.push_back(std::move(c));
                }
                ordered.push_back(std::move(rest[i]));
            }
            if (insert_at >= rest.size()) {
                for (auto &c : completions) ordered.push_back(std::move(c));
            }
            main_candidates = std::move(ordered);
        }
    }

    // ----- apply learned frequency boosts from the user dictionary -----
    if (user_ && !user_->empty()) {
        for (auto &candidate : main_candidates) {
            if (candidate.is_user || candidate.key.empty() || candidate.text.empty()) continue;
            int32_t learned = user_->weight_of(candidate.key, candidate.text);
            if (learned > 0) {
                candidate.score += 2.0 + 2.5 * std::log10(static_cast<double>(learned) + 1.0);
                candidate.is_user = true;
            }
        }
    }

    // ----- uppercase literal candidate -----
    bool has_upper = false;
    if (options_.uppercase_literal && options_.mode == InputMode::Chinese && options_.scheme != InputScheme::NineKey &&
        !display_raw_.empty()) {
        bool all_letters = true;
        for (char ch : display_raw_) {
            if (!is_ascii_letter(ch)) {
                all_letters = false;
                break;
            }
        }
        if (all_letters && display_raw_[0] >= 'A' && display_raw_[0] <= 'Z') has_upper = true;
    }

    // ----- local modes mixed into candidates -----
    std::vector<Candidate> local_candidates;
    const bool letters_only = raw_.find_first_not_of("abcdefghijklmnopqrstuvwxyz") == std::string::npos;
    if (letters_only && options_.scheme == InputScheme::Quanpin) {
        if (options_.mixed_date_time) {
            for (const auto &item : query_date_time(raw_, fixed_time_ ? *fixed_time_ : local_now())) {
                local_candidates.push_back(Candidate{item.text, raw_, source::kDateTime, item.annotation, 90.0,
                                                     static_cast<int>(raw_.size()), true, 0, false});
            }
        }
        if (options_.mixed_emoji) {
            int added = 0;
            for (const auto &item : query_emoji(raw_, 8)) {
                local_candidates.push_back(Candidate{item.text, raw_, source::kEmoji, "", 5.0 - added * 0.05,
                                                     static_cast<int>(raw_.size()), true, 0, false});
                if (++added >= 3) break;
            }
        }
        if (options_.mixed_kaomoji) {
            int added = 0;
            for (const auto &item : query_kaomoji(raw_, 8)) {
                local_candidates.push_back(Candidate{item.text, raw_, source::kKaomoji, "", 4.5 - added * 0.05,
                                                     static_cast<int>(raw_.size()), true, 0, false});
                if (++added >= 3) break;
            }
        }
        if (phrases_ && options_.mixed_quick_phrases) {
            for (const auto &item : phrases_->query(raw_, 8)) {
                local_candidates.push_back(Candidate{item.text, raw_, source::kQuickPhrase, "", 21.0,
                                                     static_cast<int>(raw_.size()), true, 0, false});
            }
        }
    }

    // Assemble: local keyword hits, literal uppercase, then main candidates.
    std::vector<Candidate> merged;
    for (auto &candidate : local_candidates) merged.push_back(std::move(candidate));
    if (has_upper) {
        merged.push_back(Candidate{display_raw_, raw_, source::kRaw, "", 1000.0, static_cast<int>(raw_.size()), true, 0,
                                   false});
    }
    for (auto &candidate : main_candidates) merged.push_back(std::move(candidate));
    if (merged.empty()) {
        merged.push_back(Candidate{display_raw_.empty() ? raw_ : display_raw_, raw_, source::kRaw, "",
                                   0.0, static_cast<int>(raw_.size()), true, 0, false});
    }
    rank_candidates(merged, 96);
    // Traditional output: convert the displayed candidates too, so the list
    // and the committed text agree.
    if (options_.traditional && options_.mode == InputMode::Chinese) {
        for (auto &candidate : merged) candidate.text = to_traditional(candidate.text);
    }
    candidates_ = std::move(merged);
}

std::string Session::select(size_t index) {
    if (index >= candidates_.size()) return {};
    Candidate candidate = candidates_[index];
    const std::string raw_before = raw_;

    // Frequency learning for Chinese candidates.
    if (options_.learning_enabled && user_) {
        bool learnable = candidate.source == source::kQuanpin || candidate.source == source::kJianpin ||
                         candidate.source == source::kFuzzy || candidate.source == source::kSentence ||
                         candidate.source == source::kPrefix || candidate.source == source::kCompletion ||
                         candidate.source == source::kUser || candidate.source == source::kNineKey;
        if (learnable) {
            std::string key = candidate.key;
            if (key.empty()) key = raw_before;
            user_->add(key, candidate.text, 1);
            user_->save();
        }
    }

    std::string text = candidate.text;
    int consumed = candidate.consumed_raw;
    if (helpcode_active_) consumed = static_cast<int>(raw_.size());
    if (consumed <= 0 || consumed >= static_cast<int>(raw_.size())) {
        raw_.clear();
        display_raw_.clear();
        candidates_.clear();
    } else {
        raw_ = raw_.substr(static_cast<size_t>(consumed));
        if (static_cast<size_t>(consumed) <= display_raw_.size()) {
            display_raw_ = display_raw_.substr(static_cast<size_t>(consumed));
        } else {
            display_raw_.clear();
        }
        refresh();
    }
    context_ += text;
    if (context_.size() > 256) context_ = context_.substr(context_.size() - 256);
    return text;
}

std::string Session::commit_raw() {
    std::string text = display_raw_.empty() ? raw_ : display_raw_;
    raw_.clear();
    display_raw_.clear();
    candidates_.clear();
    return text;
}

std::string Session::space() {
    if (options_.mode == InputMode::English) {
        if (composing()) return commit_raw();
        return options_.full_width ? "　" : " ";
    }
    if (options_.mode == InputMode::Japanese) {
        if (composing()) {
            if (!candidates_.empty()) return select(0);
            return commit_raw();
        }
        return options_.full_width ? "　" : " ";
    }
    if (options_.scheme == InputScheme::Zhuyin) {
        if (!composing()) return options_.full_width ? "　" : " ";
        // Space is the first-tone key. When the previous key already closed a
        // syllable with a tone mark, space selects the top candidate instead.
        if (dachen_is_tone_key(raw_.back())) {
            if (!candidates_.empty()) return select(0);
            return commit_raw();
        }
        raw_.push_back(' ');
        display_raw_.push_back(' ');
        refresh();
        return {};
    }
    if (!composing()) return options_.full_width ? "　" : " ";
    if (!candidates_.empty() && candidates_.front().source != source::kRaw) {
        return select(0);
    }
    return commit_raw();
}

bool Session::delete_candidate(const std::string &text) {
    if (user_ && user_->remove_by_value(text)) {
        save_user_dictionary();
        refresh();
        return true;
    }
    return false;
}

std::string Session::punctuation(char ascii) {
    std::string base;
    if (options_.chinese_punctuation) {
        base = punctuation_.translate(ascii);
    }
    if (base.empty()) base = std::string(1, ascii);
    if (options_.full_width) base = to_fullwidth(base);
    return base;
}

std::string Session::process_ascii_symbol(char ch) {
    return punctuation(ch);
}

std::string Session::closing_pair_for(char ch) {
    if (!options_.paired_punctuation) return {};
    if (ch == '(') return options_.chinese_punctuation ? "）" : ")";
    if (ch == '[') return options_.chinese_punctuation ? "】" : "]";
    if (ch == '{') return "}";
    if (ch == '<') return options_.chinese_punctuation ? "》" : ">";
    return {};
}

void Session::toggle_language() {
    options_.mode = options_.mode == InputMode::Chinese ? InputMode::English : InputMode::Chinese;
    clear_composition();
}

void Session::toggle_chinese_punctuation() {
    options_.chinese_punctuation = !options_.chinese_punctuation;
}

void Session::toggle_full_width() { options_.full_width = !options_.full_width; }

void Session::toggle_traditional() { options_.traditional = !options_.traditional; }

void Session::set_context(const std::string &text_before_cursor) { context_ = text_before_cursor; }

void Session::save_user_dictionary() {
    if (user_) user_->save();
}

bool Session::remove_user_word(const std::string &text) {
    if (!user_) return false;
    bool removed = user_->remove_by_value(text);
    if (removed) save_user_dictionary();
    return removed;
}

bool Session::pin_candidate(const std::string &text) {
    if (!user_ || text.empty()) return false;
    for (const auto &candidate : candidates_) {
        if (candidate.text != text) continue;
        std::string key = candidate.key;
        if (key.empty()) key = raw_;
        user_->pin(key, candidate.text);
        save_user_dictionary();
        refresh();
        return true;
    }
    return false;
}

void Session::add_user_word(const std::string &key, const std::string &text) {
    if (!user_ || text.empty()) return;
    user_->add(key, text, 10);
    save_user_dictionary();
}

std::vector<LocalCandidate> Session::query_emoji(const std::string &keyword, size_t limit) const {
    return msime::query_emoji(keyword, limit);
}

std::vector<LocalCandidate> Session::query_kaomoji(const std::string &keyword, size_t limit) const {
    return msime::query_kaomoji(keyword, limit);
}

std::vector<LocalCandidate> Session::query_symbols(const std::string &keyword, size_t limit) const {
    return msime::query_symbols(keyword, limit);
}

} // namespace msime
