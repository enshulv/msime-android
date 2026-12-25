#pragma once

#include <cstddef>
#include <cstdint>
#include <string>
#include <string_view>

namespace msime {

struct JapaneseEntry {
    std::string_view reading;
    std::string_view surface;
    uint16_t left = 0;
    uint16_t right = 0;
    int cost = 0;
};

struct JapaneseReadings {
    size_t first = 0;
    size_t last = 0;
};

class JapaneseDictionary {
  public:
    JapaneseDictionary() = default;
    ~JapaneseDictionary();
    JapaneseDictionary(const JapaneseDictionary &) = delete;
    JapaneseDictionary &operator=(const JapaneseDictionary &) = delete;

    bool load(const std::string &path);
    bool loaded() const { return data_ != nullptr; }
    std::string_view notice() const;

    std::string_view reading(size_t index) const;
    size_t entry_count_of(size_t index) const;
    JapaneseEntry entry(size_t index, size_t nth) const;
    JapaneseReadings starting_with(std::string_view prefix) const;
    bool find(std::string_view reading, size_t &index) const;

    size_t common_count(uint32_t first_character) const;
    JapaneseEntry common(uint32_t first_character, size_t nth) const;
    size_t auxiliary_count() const;
    JapaneseEntry auxiliary(size_t nth) const;

    int connection(uint16_t right, uint16_t left) const;

  private:
    struct Section {
        size_t offset = 0;
        size_t count = 0;
    };

    void close();
    bool parse();
    uint16_t u16(size_t offset) const;
    uint32_t u32(size_t offset) const;
    std::string_view text(size_t offset, size_t length) const;
    JapaneseEntry referenced(size_t offset) const;
    Section group_of(uint32_t first_character) const;

    const unsigned char *data_ = nullptr;
    size_t size_ = 0;
    size_t classes_ = 0;
    Section readings_;
    Section entries_;
    Section strings_;
    Section groups_;
    Section references_;
    Section auxiliaries_;
    Section notice_;
    size_t matrix_ = 0;
};

} // namespace msime
