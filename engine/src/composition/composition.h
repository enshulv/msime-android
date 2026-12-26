#pragma once

#include "msime/types/input.h"
#include "msime/types/segment.h"

#include <cstddef>
#include <cstdint>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace msime {

enum class CompositionOrigin { Spelled, AsTyped };

constexpr int kCaretAtEnd = -1;

struct CompositionEdit {
    EditUnit unit = EditUnit::Letter;
    size_t prefix = 0;
};

struct CompositionView {
    const std::string &keys;
    const std::string &typed;
    int caret;
    const std::vector<FixedSpan> &fixed;
    bool segmented = false;
    CompositionOrigin origin = CompositionOrigin::Spelled;
    std::string_view chosen = {};

    const std::string &literal() const { return typed.empty() ? keys : typed; }
};

class Composition {
  public:
    CompositionView view() const {
        const int caret = caret_ ? static_cast<int>(*caret_) : kCaretAtEnd;
        return {raw_, display_raw_, caret, fixed_, segmented_, origin_, chosen_text_};
    }
    const std::string &raw() const { return raw_; }
    const std::string &display_raw() const { return display_raw_; }
    std::string literal() const { return chosen_text_ + typed(); }
    bool empty() const { return raw_.empty(); }
    uint64_t version() const { return version_; }

    void append(char ch, const CompositionEdit &edit = {});
    void assign(const std::string &raw);
    void open_as_typed() { origin_ = CompositionOrigin::AsTyped; }
    bool remove_last(const CompositionEdit &edit = {});
    bool remove_next(const CompositionEdit &edit);
    bool move_caret(int delta, const CompositionEdit &edit);
    std::string commit(const std::string &text, int consumed, std::optional<size_t> held);
    void clear();
    void touch() { version_ = next_version(); }
    void rewrite(const std::string &keys, size_t units);
    void fix(FixedSpan span);
    void drop_head(size_t raw_length, int units);

  private:
    struct Chosen {
        std::string text;
        std::string keys;
    };

    static uint64_t next_version();
    const std::string &typed() const { return display_raw_.empty() ? raw_ : display_raw_; }
    void replace_keys(const std::string &typed);
    void consume(size_t units);
    void undo_choice(size_t prefix);
    size_t unit_count(const CompositionEdit &edit) const;
    size_t caret_offset(const CompositionEdit &edit);
    bool erase_unit(size_t unit, const CompositionEdit &edit);

    std::string raw_;
    std::string display_raw_;
    bool segmented_ = false;
    CompositionOrigin origin_ = CompositionOrigin::Spelled;
    std::vector<FixedSpan> fixed_;
    std::optional<size_t> caret_;
    std::vector<Chosen> chosen_;
    std::string chosen_text_;
    uint64_t version_ = next_version();
};

class TextContext {
  public:
    const std::string &text() const { return text_; }
    void assign(const std::string &text) { text_ = text; }
    void append(const std::string &committed);

  private:
    std::string text_;
};

} // namespace msime
