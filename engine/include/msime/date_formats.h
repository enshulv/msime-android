#pragma once

#include "msime/types/local.h"

#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace msime {

enum class DateCategory { Date, Time, Weekday, DateTime };

std::optional<DateCategory> date_keyword(std::string_view keyword);
bool is_english_date_keyword(std::string_view keyword);
const char *date_category_label(DateCategory category);

std::vector<std::string> date_time_formats(DateCategory category, const LocalDateTime &moment,
                                           const LunarCalendar *lunar);
std::vector<std::string> day_formats(const LocalDateTime &day, const LunarCalendar *lunar);
std::vector<std::string> month_formats(int year, int month);
std::vector<std::string> clock_formats(const LocalDateTime &moment, bool seconds);
std::vector<std::string> instant_formats(const LocalDateTime &moment, bool seconds);

bool valid_date(int year, int month, int day);

} // namespace msime
