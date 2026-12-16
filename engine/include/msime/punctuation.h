#pragma once

#include <string>
#include <string_view>

namespace msime {

// Chinese punctuation policy ported from MSIME-Windows
// engine/contracts/punctuation/policy.h + core/punctuation_policy.cpp.
// Keeps the alternating quote state and book-title nesting state.
class PunctuationPolicy {
  public:
    // Translate an ASCII punctuation key to its Chinese form. Returns an empty
    // string when the key is not a translatable punctuation mark.
    std::string translate(char ch);
    bool is_supported(char ch) const;

    void reset() {
        next_double_quote_opening_ = true;
        next_single_quote_opening_ = true;
        book_title_nesting_ = 0;
    }

  private:
    bool next_double_quote_opening_ = true;
    bool next_single_quote_opening_ = true;
    int book_title_nesting_ = 0;
};

// Full-width <-> half-width conversion for ASCII letters, digits, and punctuation.
std::string to_fullwidth(std::string_view text);
std::string to_halfwidth(std::string_view text);

// Paired punctuation completion: given an opening bracket, return its closing
// counterpart (empty if not a pair).
std::string paired_closing(std::string_view opening);

// Simple Simplified <-> Traditional conversion for a handful of very common
// characters used by the UI toggle. (The full table is a build-time asset in
// the Windows product; this keeps the toggle functional without a 30k table.)
std::string to_traditional(std::string_view text);
std::string to_simplified(std::string_view text);

} // namespace msime
