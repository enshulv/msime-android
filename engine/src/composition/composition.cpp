#include "composition/composition.h"

#include "msime/kana.h"
#include "msime/utf8.h"

#include <algorithm>
#include <atomic>
#include <cctype>

namespace msime {

namespace {

constexpr size_t kContextLimit = 256;

std::atomic<uint64_t> g_versions{0};

} // namespace

uint64_t Composition::next_version() {
    return ++g_versions;
}

void Composition::replace_keys(const std::string &typed) {
    display_raw_ = typed;
    raw_ = to_lower_ascii(typed);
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
    const std::string head = typed().substr(0, edit.prefix);
    std::string body = typed().substr(edit.prefix);
    if (edit.unit == EditUnit::Kana) {
        body = erase_kana_unit(body, unit);
    } else {
        body.erase(unit, 1);
    }
    replace_keys(head + body);
    if (raw_.empty()) clear();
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
    if (!chosen_.empty()) {
        undo_choice(edit.prefix);
        return true;
    }
    const size_t units = unit_count(edit);
    if (units == 0) {
        raw_.pop_back();
        if (!display_raw_.empty()) display_raw_.pop_back();
        if (raw_.empty()) clear();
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

std::string Composition::commit(const std::string &text, int consumed, std::optional<size_t> held) {
    if (held && caret_) caret_offset({EditUnit::Kana, *held});
    if (consumed <= 0 || consumed >= static_cast<int>(raw_.size())) {
        const std::string out = chosen_text_ + text;
        clear();
        return out;
    }
    if (!held) {
        consume(static_cast<size_t>(consumed));
        return text;
    }
    const size_t prefix = std::min(*held, static_cast<size_t>(consumed));
    const size_t length = static_cast<size_t>(consumed) - prefix;
    chosen_.push_back({text, typed().substr(prefix, length)});
    chosen_text_ += text;
    std::string keys = typed();
    keys.erase(prefix, length);
    caret_.reset();
    if (prefix == 0) segmented_ = true;
    replace_keys(keys);
    return {};
}

void Composition::consume(size_t units) {
    segmented_ = true;
    raw_ = raw_.substr(units);
    if (units <= display_raw_.size()) {
        display_raw_ = display_raw_.substr(units);
    } else {
        display_raw_.clear();
    }
    touch();
}

void Composition::clear() {
    segmented_ = false;
    origin_ = CompositionOrigin::Spelled;
    raw_.clear();
    display_raw_.clear();
    fixed_.clear();
    caret_.reset();
    chosen_.clear();
    chosen_text_.clear();
    touch();
}

void TextContext::append(const std::string &committed) {
    text_ += committed;
    if (text_.size() > kContextLimit) text_ = text_.substr(text_.size() - kContextLimit);
}

} // namespace msime
