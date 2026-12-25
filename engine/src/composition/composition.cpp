#include "composition/composition.h"

#include "msime/utf8.h"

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

void Composition::append(char ch) {
    display_raw_.push_back(ch);
    raw_.push_back(static_cast<char>(std::tolower(static_cast<unsigned char>(ch))));
    touch();
}

void Composition::assign(const std::string &raw) {
    segmented_ = false;
    origin_ = CompositionOrigin::Spelled;
    display_raw_ = raw;
    raw_ = to_lower_ascii(raw);
    touch();
}

bool Composition::remove_last() {
    if (raw_.empty()) return false;
    raw_.pop_back();
    if (!display_raw_.empty()) display_raw_.pop_back();
    if (raw_.empty()) {
        segmented_ = false;
        origin_ = CompositionOrigin::Spelled;
    }
    touch();
    return true;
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
    touch();
}

void TextContext::append(const std::string &committed) {
    text_ += committed;
    if (text_.size() > kContextLimit) text_ = text_.substr(text_.size() - kContextLimit);
}

} // namespace msime
