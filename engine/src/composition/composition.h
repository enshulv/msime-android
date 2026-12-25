#pragma once

#include <cstddef>
#include <cstdint>
#include <string>

namespace msime {

enum class CompositionOrigin { Spelled, AsTyped };

struct CompositionView {
    const std::string &keys;
    const std::string &typed;
    int caret;
    bool segmented = false;
    CompositionOrigin origin = CompositionOrigin::Spelled;

    const std::string &literal() const { return typed.empty() ? keys : typed; }
};

class Composition {
  public:
    CompositionView view() const { return {raw_, display_raw_, static_cast<int>(raw_.size()), segmented_, origin_}; }
    const std::string &raw() const { return raw_; }
    const std::string &display_raw() const { return display_raw_; }
    const std::string &literal() const { return display_raw_.empty() ? raw_ : display_raw_; }
    bool empty() const { return raw_.empty(); }
    uint64_t version() const { return version_; }

    void append(char ch);
    void assign(const std::string &raw);
    void open_as_typed() { origin_ = CompositionOrigin::AsTyped; }
    bool remove_last();
    void consume(size_t units);
    void clear();
    void touch() { version_ = next_version(); }

  private:
    static uint64_t next_version();

    std::string raw_;
    std::string display_raw_;
    bool segmented_ = false;
    CompositionOrigin origin_ = CompositionOrigin::Spelled;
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
