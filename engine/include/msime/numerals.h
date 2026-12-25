#pragma once

#include <cstdint>
#include <string>
#include <string_view>

namespace msime {

std::string chinese_number(int64_t value);
std::string financial_number(int64_t value);
std::string chinese_digits(std::string_view digits);
std::string financial_digits(std::string_view digits);
std::string chinese_amount(std::string_view integer, std::string_view fraction);
std::string roman_number(int value);
std::string grouped_digits(std::string_view digits);

} // namespace msime
