#pragma once

#include <cstddef>
#include <cstdint>
#include <string>

namespace msime {

class Composition {
  public:
    const std::string &raw() const { return raw_; }
    const std::string &display_raw() const { return display_raw_; }
    const std::string &literal() const { return display_raw_.empty() ? raw_ : display_raw_; }
    bool empty() const { return raw_.empty(); }
    uint64_t version() const { return version_; }

    void append(char ch);
    void assign(const std::string &raw);
    bool remove_last();
    void consume(size_t units);
    void clear();
    void touch() { ++version_; }

  private:
    std::string raw_;
    std::string display_raw_;
    uint64_t version_ = 1;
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
