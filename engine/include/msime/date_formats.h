#pragma once

#include "msime/types/local.h"

#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace msime {

enum class DateCategory { Date, Time, Weekday, DateTime };

enum class CommandDate { Date, Time, Weekday, Lunar, Quarter, DayOfYear, WeekOfYear, Zodiac };

struct DateWord {
    const char *typed;
    const char *word;
};

bool is_english_date_keyword(std::string_view keyword);
std::optional<DateCategory> date_keyword(std::string_view keyword);
std::optional<DateCategory> date_pinyin_keyword(std::string_view pinyin);
std::vector<std::string_view> command_date_keywords(DateCategory category);
const std::vector<DateWord> &date_words();
const char *date_category_label(DateCategory category);
const char *date_category_key(DateCategory category);
std::optional<DateCategory> date_category_labelled(std::string_view label);

std::vector<DateFormat> date_time_formats(DateCategory category, const LocalDateTime &moment,
                                          const LunarCalendar *lunar);
std::vector<std::string> command_date_texts(CommandDate command, const LocalDateTime &moment,
                                            const LunarCalendar *lunar);
std::vector<std::string> day_formats(const LocalDateTime &day, const LunarCalendar *lunar);
std::vector<std::string> month_formats(int year, int month);
std::vector<std::string> clock_formats(const LocalDateTime &moment, bool seconds);
std::vector<std::string> instant_formats(const LocalDateTime &moment, bool seconds);

bool valid_date(int year, int month, int day);

} // namespace msime
