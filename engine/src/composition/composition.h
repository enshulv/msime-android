#pragma once

#include "msime/types/candidate.h"
#include "msime/types/grid_reading.h"
#include "msime/types/input.h"
#include "msime/types/segment.h"

#include <cstddef>
#include <cstdint>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace msime {

constexpr int kCaretAtEnd = -1;

inline const GridState &no_grid_state() {
    static const GridState state;
    return state;
}

struct CompositionEdit {
    EditUnit unit = EditUnit::Letter;
    size_t prefix = 0;
};

enum class CompositionOrigin { Spelled, Grid, Menu, AsTyped };

struct CompositionView {
    const std::string &keys;
    const std::string &typed;
    int caret;
    const std::vector<FixedSpan> &fixed;
    bool segmented = false;
    std::string_view chosen = {};
    std::string_view listing = {};
    int paged = 0;
    const GridState &grid = no_grid_state();
    CompositionOrigin origin = CompositionOrigin::Spelled;

    const std::string &literal() const { return typed.empty() ? keys : typed; }
};

struct PickRecord {
    std::vector<Candidate> offered;
    std::string input;
    int64_t now = 0;
    std::string kana;
    std::string grid_slot;
    size_t index = 0;
    std::string writing;
    bool by_character = false;
    bool learnable = false;
};

class Composition {
  public:
    CompositionView view() const {
        const int caret = caret_ ? static_cast<int>(*caret_) : kCaretAtEnd;
        return {raw_, display_raw_, caret, fixed_, segmented_, chosen_text_, listing_, paged_, grid_, origin_};
    }
    const std::string &raw() const { return raw_; }
    std::string literal() const { return chosen_text_ + typed(); }
    bool empty() const { return raw_.empty() && !holds_picks(); }
    bool holds_picks() const { return !chosen_.empty() && chosen_.back().held.has_value(); }
    bool just_picked() const { return just_picked_; }
    uint64_t version() const { return version_; }

    void append(char ch, const CompositionEdit &edit = {});
    void insert_kana(std::string_view spelling, const CompositionEdit &edit);
    void append_paged(char ch);
    void assign(const std::string &raw);
    bool open_mode(char letter) {
        assign(std::string(1, letter));
        origin_ = CompositionOrigin::Menu;
        return true;
    }
    void open_as_typed() { origin_ = CompositionOrigin::AsTyped; }
    bool remove_last(const CompositionEdit &edit = {});
    bool remove_next(const CompositionEdit &edit);
    bool move_caret(int delta, const CompositionEdit &edit);
    std::string commit(const std::string &text, int consumed, std::optional<size_t> held, size_t dropped_tail = 0);
    void hold(const std::string &text, size_t consumed, size_t dropped_tail, PickRecord record);
    bool undo_pick();
    std::string picked_text() const;
    std::vector<PickRecord> take_picks();
    void clear();
    void touch() {
        just_picked_ = false;
        listing_.clear();
        version_ = next_version();
    }
    bool open_listing(const Candidate &entry) {
        if (entry.source != Source::DateMenu) return false;
        touch();
        listing_ = entry.annotation;
        return true;
    }
    bool close_listing() {
        if (listing_.empty()) return false;
        touch();
        return true;
    }
    void rewrite(const std::string &keys, size_t units);
    void fix(FixedSpan span);
    void drop_head(size_t raw_length, int units);
    void grid_append(char ch);
    bool grid_remove_last();
    bool grid_remove_next();
    bool grid_move_caret(size_t position);
    bool has_key_before_caret() const { return grid_.helpcode.open || grid_caret() > 0; }
    size_t grid_caret() const { return caret_ ? *caret_ : raw_.size(); }
    bool type_helpcode(char ch);
    bool pick_helpcode(const GridChoice &choice);
    void append_characters(bool on) { appends_characters_ = on; }
    bool appends_characters() const { return appends_characters_; }
    void show_single_characters(bool only);
    bool single_characters() const { return single_characters_; }
    bool lock_reading(const GridChoice &choice);
    bool narrow_initial(const GridChoice &choice);
    std::string take_key(const GridChoice &choice);
    std::string spelled() const;

  private:
    void place_caret(size_t position);
    void erase(size_t position);
    void unlock_past(size_t position);
    bool undo_step();
    void release_last_lock();
    void end_grid_if_no_codes();

    GridState grid_;

    struct Held {
        std::string tail;
        std::string remaining;
        GridState grid;
        bool segmented = false;
        int paged = 0;
        PickRecord record;
    };

    struct Chosen {
        std::string text;
        std::string keys;
        std::optional<Held> held;
    };

    static uint64_t next_version();
    const std::string &typed() const { return display_raw_.empty() ? raw_ : display_raw_; }
    void replace_keys(const std::string &typed);
    void consume(size_t units, size_t dropped_tail = 0);
    void undo_choice(size_t prefix);
    void restore_grid(const Held &held, size_t units, bool untouched);
    size_t unit_count(const CompositionEdit &edit) const;
    size_t caret_offset(const CompositionEdit &edit);
    bool erase_unit(size_t unit, const CompositionEdit &edit);

    std::string raw_;
    std::string display_raw_;
    bool segmented_ = false;
    std::vector<FixedSpan> fixed_;
    std::optional<size_t> caret_;
    std::vector<Chosen> chosen_;
    std::string chosen_text_;
    std::string listing_;
    uint64_t version_ = next_version();
    int paged_ = 0;
    bool single_characters_ = false;
    bool just_picked_ = false;
    bool appends_characters_ = false;
    CompositionOrigin origin_ = CompositionOrigin::Spelled;
};

} // namespace msime
