#pragma once

#include "msime/dictionary.h"
#include "msime/helpcode.h"
#include "msime/lattice.h"
#include "msime/local_modes.h"
#include "msime/nine_key.h"
#include "msime/punctuation.h"
#include "msime/shuangpin.h"
#include "msime/user_dictionary.h"

#include <cstdint>
#include <memory>
#include <optional>
#include <string>
#include <vector>

namespace msime {

enum class InputScheme {
    Quanpin = 0,
    Shuangpin = 1,
    NineKey = 2, // nine-key / 14-key / 18-key grids (grid selected separately)
    Wubi = 3,    // wubi86 code table
    Zhuyin = 4,  // Dachen bopomofo keyboard
};

enum class InputMode {
    Chinese = 0,
    English = 1,
    Japanese = 2, // romaji -> kana
};

struct SessionOptions {
    InputScheme scheme = InputScheme::Quanpin;
    InputMode mode = InputMode::Chinese;
    ShuangpinScheme shuangpin = ShuangpinScheme::Xiaohe;
    KeyGrid grid = KeyGrid::NineKey;
    uint32_t fuzzy_rules = 0;

    bool jianpin_enabled = true;
    bool sentence_enabled = true;
    bool prefix_completion_enabled = true;
    bool english_enabled = true;
    bool mixed_emoji = true;
    bool mixed_kaomoji = true;
    bool mixed_date_time = true;
    bool mixed_quick_phrases = true;
    bool v_mode_enabled = true;
    bool learning_enabled = true;
    bool chinese_punctuation = true;
    bool full_width = false;
    bool traditional = false;
    bool paired_punctuation = true;
    bool uppercase_literal = true;
    bool nine_key_english = true;
    bool candidate_auto_learn = true;
    bool helpcode_enabled = true;
};

class Session {
  public:
    Session();

    // Resources are non-owning and must outlive the session.
    void set_dictionary(const Dictionary *dict) { dict_ = dict; }
    void set_english_dictionary(const Dictionary *english) { english_ = english; }
    void set_wubi_dictionary(const Dictionary *wubi) { wubi_ = wubi; }
    void set_zhuyin_dictionary(const Dictionary *zhuyin) { zhuyin_ = zhuyin; }
    void set_helpcode_table(const HelpcodeTable *table) { helpcode_ = table; }
    void set_user_dictionary(UserDictionary *user) { user_ = user; }
    void set_quick_phrases(QuickPhrases *phrases) { phrases_ = phrases; }
    void set_options(const SessionOptions &options);
    const SessionOptions &options() const { return options_; }
    void set_fixed_time(const LocalDateTime &time) { fixed_time_ = time; }

    // ----- composition -----
    bool composing() const { return !raw_.empty(); }
    const std::string &raw() const { return raw_; }
    std::string preedit() const;
    int caret() const { return static_cast<int>(raw_.size()); }

    // Append a typed character. `letter` is a-z / A-Z / ' / ';' ; returns true
    // when the key was consumed into the composition.
    bool input_letter(char letter);
    bool input_digit(char digit);
    // Append raw characters directly (for pasted input in tests).
    void set_raw(const std::string &raw);
    bool backspace();
    void clear_composition();
    // Removes the whole composition and returns what should be committed raw.
    std::string take_raw();

    // ----- candidates -----
    void refresh();
    const std::vector<Candidate> &candidates() const { return candidates_; }
    // Select candidate by index in the full candidate list. Returns the text to
    // commit and updates the composition (leftover input stays for partial
    // candidates). Returns an empty string when index is out of range.
    std::string select(size_t index);
    // Commit the literal composition text.
    std::string commit_raw();
    // Space: commit top candidate (or literal when none), returns committed text.
    std::string space();
    // Select the candidate whose text matches exactly (for tap-and-hold delete etc).
    bool delete_candidate(const std::string &text);

    // ----- punctuation / direct keys -----
    // Translate a punctuation key according to options. Returns UTF-8 text.
    std::string punctuation(char ascii);
    // Process a direct character in Chinese mode: punctuation translation,
    // full-width/traditional conversion.
    std::string process_ascii_symbol(char ch);
    // Closing pair for a just-typed opening bracket (empty when none).
    std::string closing_pair_for(char ch);

    // ----- mode / options -----
    void toggle_language();
    void toggle_chinese_punctuation();
    void toggle_full_width();
    void toggle_traditional();
    void set_scheme(InputScheme scheme);
    void set_grid(KeyGrid grid);
    void set_fuzzy_rules(uint32_t rules) { options_.fuzzy_rules = rules; }

    // ----- context / learning -----
    void set_context(const std::string &text_before_cursor);
    void save_user_dictionary();
    // Deletes a user dictionary word by text (from candidate management UI).
    bool remove_user_word(const std::string &text);
    // Pins the candidate with `text` (from the current candidate list) to the
    // top of its reading. Returns true when such a candidate exists.
    bool pin_candidate(const std::string &text);
    // Adds a user word explicitly (key may be empty -> literal).
    void add_user_word(const std::string &key, const std::string &text);

    // Emoji/symbol/kaomoji queries exposed for panels.
    std::vector<LocalCandidate> query_emoji(const std::string &keyword, size_t limit = 16) const;
    std::vector<LocalCandidate> query_kaomoji(const std::string &keyword, size_t limit = 16) const;
    std::vector<LocalCandidate> query_symbols(const std::string &keyword, size_t limit = 16) const;

  private:
    DecodeOptions decode_options() const;

    const Dictionary *dict_ = nullptr;
    const Dictionary *english_ = nullptr;
    const Dictionary *wubi_ = nullptr;
    const Dictionary *zhuyin_ = nullptr;
    const HelpcodeTable *helpcode_ = nullptr;
    UserDictionary *user_ = nullptr;
    QuickPhrases *phrases_ = nullptr;
    SessionOptions options_;

    std::string raw_;
    std::string display_raw_; // preserves original case for literal candidates
    std::string active_helpcode_; // trailing uppercase shape code (e.g. "ek")
    bool helpcode_active_ = false;
    std::vector<Candidate> candidates_;
    std::string context_;
    std::optional<LocalDateTime> fixed_time_;
    PunctuationPolicy punctuation_;
    std::unique_ptr<NineKeyDecoder> nine_key_;
    KeyGrid nine_key_grid_ = KeyGrid::NineKey;
};

} // namespace msime
