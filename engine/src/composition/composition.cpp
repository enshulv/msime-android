#include "composition/composition.h"

#include "msime/utf8.h"

#include <cctype>

namespace msime {

namespace {

constexpr size_t kContextLimit = 256;

} // namespace

void Composition::append(char ch) {
    display_raw_.push_back(ch);
    raw_.push_back(static_cast<char>(std::tolower(static_cast<unsigned char>(ch))));
    ++version_;
}

void Composition::assign(const std::string &raw) {
    display_raw_ = raw;
    raw_ = to_lower_ascii(raw);
    ++version_;
}

bool Composition::remove_last() {
    if (raw_.empty()) return false;
    raw_.pop_back();
    if (!display_raw_.empty()) display_raw_.pop_back();
    ++version_;
    return true;
}

void Composition::consume(size_t units) {
    raw_ = raw_.substr(units);
    if (units <= display_raw_.size()) {
        display_raw_ = display_raw_.substr(units);
    } else {
        display_raw_.clear();
    }
    ++version_;
}

void Composition::clear() {
    raw_.clear();
    display_raw_.clear();
    ++version_;
}

void TextContext::append(const std::string &committed) {
    text_ += committed;
    if (text_.size() > kContextLimit) text_ = text_.substr(text_.size() - kContextLimit);
}

} // namespace msime
