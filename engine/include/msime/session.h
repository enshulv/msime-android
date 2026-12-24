#pragma once

#include "msime/learning/quick_phrases.h"
#include "msime/learning/user_dictionary.h"
#include "msime/options.h"
#include "msime/resources/dictionary.h"
#include "msime/resources/helpcode.h"
#include "msime/types/candidate.h"
#include "msime/types/local.h"

#include <cstdint>
#include <memory>
#include <string>
#include <string_view>
#include <vector>

namespace msime {

class Session {
  public:
    Session();
    ~Session();

    void set_dictionary(const Dictionary *dictionary);
    void set_english_dictionary(const Dictionary *english);
    void set_wubi_dictionary(const Dictionary *wubi);
    void set_zhuyin_dictionary(const Dictionary *zhuyin);
    void set_helpcode_table(const HelpcodeTable *table);
    void set_user_dictionary(UserDictionary *user);
    void set_quick_phrases(QuickPhrases *phrases);
    void set_options(const SessionOptions &options);
    bool set_option(std::string_view key, int value);
    const SessionOptions &options() const;
    void set_fixed_time(const LocalDateTime &time);

    bool composing() const;
    const std::string &raw() const;
    uint64_t composition_version() const;
    std::string preedit() const;
    int caret() const;

    bool input_letter(char letter);
    bool input_digit(char digit);
    void set_raw(const std::string &raw);
    bool backspace();
    void clear_composition();
    std::string take_raw();

    void refresh();
    const std::vector<Candidate> &candidates() const;
    bool submit_external(uint64_t version, const std::string &source, const std::string &text,
                         const std::string &annotation, int priority);
    std::string select(size_t index);
    std::string commit_raw();
    std::string space();
    bool delete_candidate(const std::string &text);

    std::string punctuation(char ascii);
    std::string process_ascii_symbol(char ch);
    std::string closing_pair_for(char ch);

    void toggle_language();
    void toggle_chinese_punctuation();
    void toggle_full_width();
    void toggle_traditional();
    void set_scheme(InputScheme scheme);
    void set_grid(KeyGrid grid);
    void set_fuzzy_rules(uint32_t rules);

    void set_context(const std::string &text_before_cursor);
    void save_user_dictionary();
    bool remove_user_word(const std::string &text);
    bool pin_candidate(const std::string &text);
    void add_user_word(const std::string &key, const std::string &text);

    std::vector<LocalCandidate> query_emoji(const std::string &keyword, size_t limit = 16) const;
    std::vector<LocalCandidate> query_kaomoji(const std::string &keyword, size_t limit = 16) const;
    std::vector<LocalCandidate> query_symbols(const std::string &keyword, size_t limit = 16) const;

  private:
    struct Impl;
    std::unique_ptr<Impl> impl_;
};

} // namespace msime
