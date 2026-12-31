#include "composition/composition.h"

#include "msime/kana.h"
#include "msime/utf8.h"

#include <algorithm>
#include <atomic>
#include <cctype>

namespace msime {

namespace {

std::atomic<uint64_t> g_versions{0};

size_t end_of(const ReadingLock &lock) {
    return lock.start + lock.syllable.size();
}

} // namespace

uint64_t Composition::next_version() {
    return ++g_versions;
}

void Composition::replace_keys(const std::string &typed) {
    display_raw_ = typed;
    raw_ = to_lower_ascii(typed);
    touch();
}

void Composition::append_paged(char ch) {
    const int paged = paged_;
    append(ch);
    paged_ = paged + 1;
    touch();
}

size_t Composition::unit_count(const CompositionEdit &edit) const {
    if (raw_.size() <= edit.prefix) return 0;
    const std::string body = typed().substr(edit.prefix);
    return edit.unit == EditUnit::Kana ? kana_unit_count(body) : body.size();
}

size_t Composition::caret_offset(const CompositionEdit &edit) {
    if (!caret_) return raw_.size();
    if (edit.unit == EditUnit::Letter) return std::min(edit.prefix + *caret_, raw_.size());
    const KanaSplit split = split_kana(typed().substr(edit.prefix), *caret_);
    replace_keys(typed().substr(0, edit.prefix) + split.keys);
    return edit.prefix + split.offset;
}

void Composition::append(char ch, const CompositionEdit &edit) {
    paged_ = 0;
    if (!caret_) {
        display_raw_.push_back(ch);
        raw_.push_back(static_cast<char>(std::tolower(static_cast<unsigned char>(ch))));
        touch();
        return;
    }
    const size_t offset = caret_offset(edit);
    std::string keys = typed();
    keys.insert(offset, 1, ch);
    replace_keys(keys);
    const std::string head = keys.substr(edit.prefix, offset + 1 - edit.prefix);
    caret_ = edit.unit == EditUnit::Kana ? kana_unit_count(head) : head.size();
    if (*caret_ >= unit_count(edit)) caret_.reset();
}

void Composition::insert_kana(std::string_view spelling, const CompositionEdit &edit) {
    if (!caret_) {
        display_raw_.append(spelling);
        raw_.append(spelling);
        touch();
        return;
    }
    const size_t offset = caret_offset(edit);
    std::string keys = typed();
    keys.insert(offset, spelling);
    replace_keys(keys);
    ++*caret_;
    if (*caret_ >= unit_count(edit)) caret_.reset();
}

void Composition::assign(const std::string &raw) {
    clear();
    replace_keys(raw);
}

void Composition::rewrite(const std::string &keys, size_t units) {
    raw_ = keys;
    display_raw_ = keys;
    fixed_.erase(
        std::remove_if(fixed_.begin(), fixed_.end(),
                       [&](const FixedSpan &span) { return static_cast<size_t>(span.start + span.length) > units; }),
        fixed_.end());
    touch();
}

void Composition::fix(FixedSpan span) {
    fixed_.erase(std::remove_if(fixed_.begin(), fixed_.end(),
                                [&](const FixedSpan &old) {
                                    return old.start < span.start + span.length && span.start < old.start + old.length;
                                }),
                 fixed_.end());
    fixed_.push_back(std::move(span));
    touch();
}

void Composition::drop_head(size_t raw_length, int units) {
    consume(raw_length);
    fixed_.erase(
        std::remove_if(fixed_.begin(), fixed_.end(), [&](const FixedSpan &span) { return span.start < units; }),
        fixed_.end());
    for (auto &span : fixed_) span.start -= units;
}

bool Composition::erase_unit(size_t unit, const CompositionEdit &edit) {
    unlock_past(edit.prefix + unit);
    const std::string head = typed().substr(0, edit.prefix);
    std::string body = typed().substr(edit.prefix);
    if (edit.unit == EditUnit::Kana) {
        body = erase_kana_unit(body, unit);
    } else {
        body.erase(unit, 1);
    }
    replace_keys(head + body);
    if (empty()) clear();
    return true;
}

void Composition::undo_choice(size_t prefix) {
    const Chosen last = chosen_.back();
    chosen_.pop_back();
    chosen_text_.resize(chosen_text_.size() - last.text.size());
    std::string keys = typed();
    keys.insert(std::min(prefix, keys.size()), last.keys);
    caret_.reset();
    replace_keys(keys);
    if (chosen_.empty()) segmented_ = false;
}

bool Composition::remove_last(const CompositionEdit &edit) {
    if (raw_.empty()) return false;
    if (!listing_.empty()) {
        touch();
        return true;
    }
    if (paged_ > 0) --paged_;
    if (!chosen_.empty() && !chosen_.back().held) {
        undo_choice(edit.prefix);
        return true;
    }
    const size_t units = unit_count(edit);
    if (units == 0) {
        raw_.pop_back();
        if (!display_raw_.empty()) display_raw_.pop_back();
        if (empty()) clear();
        touch();
        return true;
    }
    const size_t at = caret_ ? std::min(*caret_, units) : units;
    if (at == 0) return true;
    if (caret_) caret_ = at - 1;
    return erase_unit(at - 1, edit);
}

bool Composition::remove_next(const CompositionEdit &edit) {
    if (!caret_ || *caret_ >= unit_count(edit)) return false;
    erase_unit(*caret_, edit);
    if (caret_ && *caret_ >= unit_count(edit)) caret_.reset();
    return true;
}

bool Composition::move_caret(int delta, const CompositionEdit &edit) {
    const auto units = static_cast<long long>(unit_count(edit));
    if (units == 0) return false;
    const long long at = caret_ ? static_cast<long long>(*caret_) : units;
    const long long next = std::clamp(at + delta, 0LL, units);
    if (next == at) return false;
    caret_.reset();
    if (next < units) caret_ = static_cast<size_t>(next);
    touch();
    return true;
}

std::string Composition::spelled() const {
    std::string out;
    size_t at = 0;
    for (const auto &lock : grid_.locks) {
        out += raw_.substr(at, lock.start - at);
        if (!out.empty() && out.back() != '\'') out.push_back('\'');
        out += lock.syllable;
        at = end_of(lock);
    }
    std::string rest = raw_.substr(at);
    if (!grid_.locks.empty() && !rest.empty() && rest.front() != '\'') out.push_back('\'');
    if (grid_.initial && !rest.empty()) {
        const size_t first = rest.front() == '\'' ? 1 : 0;
        if (first < rest.size()) rest[first] = grid_.initial;
    }
    return out + rest;
}

bool Composition::type_helpcode(char ch) {
    GridHelpcode &helpcode = grid_.helpcode;
    if (ch == '|') {
        helpcode.open = true;
    } else if (!helpcode.open || ch == '\'') {
        return false;
    } else {
        helpcode.keys.push_back(ch);
        helpcode.picked.push_back('\0');
    }
    touch();
    return true;
}

bool Composition::pick_helpcode(const GridChoice &choice) {
    GridHelpcode &helpcode = grid_.helpcode;
    if (choice.text.size() != helpcode.picked.size()) return false;
    helpcode.picked = to_lower_ascii(choice.text);
    touch();
    return true;
}

void Composition::show_single_characters(bool only) {
    single_characters_ = only && !raw_.empty();
    const bool picked = just_picked_;
    touch();
    just_picked_ = picked;
}

void Composition::place_caret(size_t position) {
    caret_.reset();
    if (position < raw_.size()) caret_ = position;
}

void Composition::grid_append(char ch) {
    if (raw_.empty()) origin_ = CompositionOrigin::Grid;
    if (type_helpcode(ch)) return;
    grid_.helpcode = {};
    const size_t at = grid_caret();
    unlock_past(at);
    display_raw_.insert(display_raw_.begin() + static_cast<std::ptrdiff_t>(std::min(at, display_raw_.size())), ch);
    raw_.insert(raw_.begin() + static_cast<std::ptrdiff_t>(at),
                static_cast<char>(std::tolower(static_cast<unsigned char>(ch))));
    place_caret(at + 1);
    touch();
}

void Composition::erase(size_t position) {
    unlock_past(position);
    const bool joins_cuts =
        position > 0 && position + 1 < raw_.size() && raw_[position - 1] == '\'' && raw_[position + 1] == '\'';
    const size_t count = joins_cuts ? 2 : 1;
    raw_.erase(position, count);
    if (position < display_raw_.size()) display_raw_.erase(position, count);
    if (grid_.initial && raw_.size() < grid_.initial_length) grid_.initial_length = raw_.size();
    const size_t locked = grid_.locks.empty() ? 0 : end_of(grid_.locks.back());
    if (raw_.size() <= locked) grid_.initial = 0;
}

void Composition::unlock_past(size_t position) {
    auto &locks = grid_.locks;
    locks.erase(
        std::remove_if(locks.begin(), locks.end(), [&](const ReadingLock &lock) { return end_of(lock) > position; }),
        locks.end());
}

bool Composition::undo_step() {
    if (caret_) return false;
    if (grid_.initial && raw_.size() == grid_.initial_length) {
        grid_.initial = 0;
        return true;
    }
    if (grid_.locks.empty() || !grid_.locks.back().undoable) return false;
    const size_t trailing = !raw_.empty() && raw_.back() == '\'' ? 1 : 0;
    if (end_of(grid_.locks.back()) + trailing != raw_.size()) return false;
    release_last_lock();
    return true;
}

void Composition::release_last_lock() {
    const ReadingLock lock = grid_.locks.back();
    grid_.locks.pop_back();
    const size_t padded = end_of(lock) - lock.padding.size();
    raw_.erase(padded, lock.padding.size());
    if (padded < display_raw_.size()) display_raw_.erase(padded, lock.padding.size());
    for (auto cut = lock.removed_cuts.rbegin(); cut != lock.removed_cuts.rend(); ++cut) {
        const size_t at = std::min(*cut, raw_.size());
        const bool cut_already = (at > 0 && raw_[at - 1] == '\'') || (at < raw_.size() && raw_[at] == '\'');
        if (cut_already) continue;
        raw_.insert(at, 1, '\'');
        display_raw_.insert(std::min(at, display_raw_.size()), 1, '\'');
    }
    caret_.reset();
    grid_.initial = lock.initial;
    grid_.initial_length = raw_.size();
}

bool Composition::grid_remove_last() {
    if (raw_.empty()) return false;
    GridHelpcode &helpcode = grid_.helpcode;
    if (helpcode.open) {
        if (helpcode.keys.empty()) {
            helpcode.open = false;
        } else {
            helpcode.keys.pop_back();
            helpcode.picked.assign(helpcode.keys.size(), '\0');
        }
        touch();
        return true;
    }
    const size_t at = grid_caret();
    if (!undo_step() && at > 0) {
        erase(at - 1);
        place_caret(at - 1);
    }
    end_grid_if_no_codes();
    touch();
    return true;
}

void Composition::end_grid_if_no_codes() {
    if (raw_.find_first_not_of('\'') != std::string::npos) return;
    if (!holds_picks()) return clear();
    raw_.clear();
    display_raw_.clear();
    caret_.reset();
    grid_ = {};
}

bool Composition::grid_remove_next() {
    grid_.helpcode = {};
    const size_t at = grid_caret();
    if (at >= raw_.size()) return false;
    erase(at);
    place_caret(at);
    end_grid_if_no_codes();
    touch();
    return true;
}

bool Composition::grid_move_caret(size_t position) {
    if (position > raw_.size()) return false;
    grid_.helpcode = {};
    place_caret(position);
    return true;
}

bool Composition::lock_reading(const GridChoice &choice) {
    if (choice.replaces_last && !grid_.locks.empty()) release_last_lock();
    ReadingLock lock;
    lock.start = choice.start;
    lock.syllable = to_lower_ascii(choice.text);
    lock.padding = choice.padding;
    lock.initial = grid_.initial;
    raw_ += choice.padding;
    display_raw_ += choice.padding;
    for (size_t at = lock.start + 1; at <= end_of(lock) && at < raw_.size();) {
        if (raw_[at] != '\'') {
            ++at;
            continue;
        }
        lock.removed_cuts.push_back(at);
        raw_.erase(at, 1);
        if (at < display_raw_.size()) display_raw_.erase(at, 1);
    }
    grid_.initial = 0;
    grid_.locks.push_back(std::move(lock));
    caret_.reset();
    touch();
    return true;
}

bool Composition::narrow_initial(const GridChoice &choice) {
    if (choice.replaces_last && !grid_.locks.empty()) release_last_lock();
    grid_.initial = static_cast<char>(std::tolower(static_cast<unsigned char>(choice.text.front())));
    grid_.initial_length = raw_.size();
    caret_.reset();
    touch();
    return true;
}

std::string Composition::take_key(const GridChoice &choice) {
    const size_t at = grid_caret();
    const size_t before = raw_.size();
    erase(choice.start);
    const size_t removed = before - raw_.size();
    place_caret(at > choice.start ? at - std::min(at - choice.start, removed) : at);
    end_grid_if_no_codes();
    touch();
    return choice.text;
}

std::string Composition::commit(const std::string &text, int consumed, std::optional<size_t> held,
                                size_t dropped_tail) {
    if (held && caret_) caret_offset({EditUnit::Kana, *held});
    if (consumed <= 0 || consumed >= static_cast<int>(raw_.size())) {
        const std::string out = chosen_text_ + text;
        clear();
        return out;
    }
    if (!held) {
        consume(static_cast<size_t>(consumed), dropped_tail);
        return text;
    }
    const size_t prefix = std::min(*held, static_cast<size_t>(consumed));
    const size_t length = static_cast<size_t>(consumed) - prefix;
    chosen_.push_back({text, typed().substr(prefix, length), std::nullopt});
    chosen_text_ += text;
    std::string keys = typed();
    keys.erase(prefix, length);
    caret_.reset();
    if (prefix == 0) segmented_ = true;
    replace_keys(keys);
    return {};
}

void Composition::hold(const std::string &text, size_t consumed, size_t dropped_tail, PickRecord record) {
    Held held;
    held.grid = grid_;
    held.segmented = segmented_;
    held.paged = paged_;
    held.tail = typed().substr(typed().size() - dropped_tail);
    held.record = std::move(record);
    std::string keys = typed().substr(0, consumed);
    consume(consumed, dropped_tail);
    held.remaining = typed();
    chosen_.push_back({text, std::move(keys), std::move(held)});
    chosen_text_ += text;
    just_picked_ = true;
}

bool Composition::undo_pick() {
    if (chosen_.empty() || !chosen_.back().held) return false;
    const Chosen last = std::move(chosen_.back());
    chosen_.pop_back();
    chosen_text_.resize(chosen_text_.size() - last.text.size());
    const Held &held = *last.held;
    const bool untouched = typed() == held.remaining;
    const std::string keys = last.keys + typed() + (untouched ? held.tail : std::string());
    restore_grid(held, last.keys.size(), untouched);
    segmented_ = held.segmented;
    paged_ = held.paged;
    caret_.reset();
    replace_keys(keys);
    return true;
}

void Composition::restore_grid(const Held &held, size_t units, bool untouched) {
    if (untouched) {
        grid_ = held.grid;
        return;
    }
    std::vector<ReadingLock> locks;
    for (const auto &lock : held.grid.locks) {
        if (lock.start < units) locks.push_back(lock);
    }
    for (auto lock : grid_.locks) {
        lock.start += units;
        for (auto &cut : lock.removed_cuts) cut += units;
        locks.push_back(std::move(lock));
    }
    grid_.locks = std::move(locks);
    if (grid_.initial) grid_.initial_length += units;
}

std::string Composition::picked_text() const {
    std::string out;
    for (const auto &choice : chosen_) {
        if (choice.held) out += choice.text;
    }
    return out;
}

std::vector<PickRecord> Composition::take_picks() {
    std::vector<PickRecord> out;
    std::string kept;
    std::vector<Chosen> others;
    for (auto &choice : chosen_) {
        if (choice.held) {
            out.push_back(std::move(choice.held->record));
        } else {
            kept += choice.text;
            others.push_back(std::move(choice));
        }
    }
    if (out.empty()) return out;
    chosen_ = std::move(others);
    chosen_text_ = std::move(kept);
    touch();
    return out;
}

void Composition::consume(size_t units, size_t dropped_tail) {
    segmented_ = true;
    paged_ = 0;
    caret_.reset();
    raw_ = raw_.substr(units);
    if (units <= display_raw_.size()) {
        display_raw_ = display_raw_.substr(units);
    } else {
        display_raw_.clear();
    }
    auto &locks = grid_.locks;
    locks.erase(std::remove_if(locks.begin(), locks.end(), [&](const ReadingLock &lock) { return lock.start < units; }),
                locks.end());
    for (auto &lock : locks) {
        lock.start -= units;
        lock.undoable = false;
        auto &cuts = lock.removed_cuts;
        cuts.erase(std::remove_if(cuts.begin(), cuts.end(), [&](size_t cut) { return cut <= units; }), cuts.end());
        for (auto &cut : cuts) cut -= units;
    }
    grid_.initial = 0;
    grid_.helpcode = {};
    raw_.resize(raw_.size() - std::min(dropped_tail, raw_.size()));
    display_raw_.resize(std::min(display_raw_.size(), raw_.size()));
    touch();
}

void Composition::clear() {
    segmented_ = false;
    paged_ = 0;
    single_characters_ = false;
    appends_characters_ = false;
    raw_.clear();
    display_raw_.clear();
    fixed_.clear();
    caret_.reset();
    chosen_.clear();
    chosen_text_.clear();
    grid_ = {};
    origin_ = CompositionOrigin::Spelled;
    touch();
}

} // namespace msime
