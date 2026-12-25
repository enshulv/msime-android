#pragma once

#include "msime/learning/records.h"

#include <cstdint>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace msime {
namespace learning {

inline constexpr char kRecordSeparator = '\x1e';

uint32_t crc32(std::string_view bytes);
std::string hex32(uint32_t value);
std::string checksummed(const std::string &content);
std::optional<std::string_view> verified(std::string_view line);

std::vector<std::string_view> split_on(std::string_view text, char separator);
std::optional<int64_t> parse_number(std::string_view text);

std::string encode_record(const Record &record);
std::optional<Record> decode_record(std::string_view text);

} // namespace learning
} // namespace msime
