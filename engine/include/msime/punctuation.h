#pragma once

#include "msime/options.h"

#include <cstddef>
#include <cstdint>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace msime {

struct PunctuationContext {
    std::optional<std::string> before;
    std::optional<std::string> after;
    bool composing = false;
    bool caps_lock = false;
    uint64_t now_ms = 0;
    bool japanese = false;
    size_t highlight = 0;
};

struct PunctuationEdit {
    std::string replaces;
    std::string insert;
    std::string closing;
    bool move_right = false;
};

bool chinese_marks(const SessionOptions &options, bool caps_lock);

class PunctuationPolicy {
  public:
    std::string translate(char ch);
    bool is_supported(char ch) const;

    PunctuationEdit press(char key, const SessionOptions &options, const PunctuationContext &context);
    std::optional<PunctuationEdit> space(const SessionOptions &options, const PunctuationContext &context);
    void interrupt();
    void forget_pairs();
    void deleted(std::string_view before);
    void forget_records();
    void reset();

  private:
    struct Fresh {
        std::string chinese;
        std::string english;
        std::optional<std::string> preceding;
        char key;
    };
    struct Converted {
        std::string chinese;
        std::string english;
        std::optional<std::string> preceding;
        char key;
        uint64_t at_ms;
    };

    std::string mark_for(char key, const SessionOptions &options, bool japanese);

    bool next_double_quote_opening_ = true;
    bool next_single_quote_opening_ = true;
    int book_title_nesting_ = 0;
    std::vector<std::string> pairs_;
    std::optional<Fresh> fresh_;
    std::optional<Converted> converted_;
};

std::string paired_closing(std::string_view opening);
std::string japanese_mark(char key);
std::string closing_pair_for_key(char ch, const SessionOptions &options);

} // namespace msime
