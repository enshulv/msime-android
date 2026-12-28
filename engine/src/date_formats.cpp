#include "msime/date_formats.h"

#include "msime/numerals.h"

#include <algorithm>
#include <cstdio>

namespace msime {

namespace {

constexpr const char *kWeekdays[] = {"星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六"};
constexpr const char *kShortWeekdays[] = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
constexpr const char *kEnglishWeekdays[] = {"Sunday",   "Monday", "Tuesday", "Wednesday",
                                            "Thursday", "Friday", "Saturday"};

std::string number(int value, int width = 1) {
    char buffer[16];
    std::snprintf(buffer, sizeof(buffer), "%0*d", width, value);
    return buffer;
}

bool leap(int year) {
    return year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
}

int month_days(int year, int month) {
    constexpr int kDays[] = {31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};
    return month == 2 && leap(year) ? 29 : kDays[month - 1];
}

int weekday_of(int year, int month, int day) {
    constexpr int kOffsets[] = {0, 3, 2, 5, 0, 3, 5, 1, 4, 6, 2, 4};
    const int shifted = month < 3 ? year - 1 : year;
    return (shifted + shifted / 4 - shifted / 100 + shifted / 400 + kOffsets[month - 1] + day) % 7;
}

int weekday(const LocalDateTime &moment) {
    return std::clamp(moment.weekday, 0, 6);
}

int iso_weeks(int year) {
    const int january = weekday_of(year, 1, 1);
    return january == 4 || (leap(year) && january == 3) ? 53 : 52;
}

std::string iso_week(const LocalDateTime &day) {
    int ordinal = day.day;
    for (int month = 1; month < day.month; ++month) ordinal += month_days(day.year, month);
    const int monday_based = (weekday(day) + 6) % 7 + 1;
    int year = day.year;
    int week = (ordinal - monday_based + 10) / 7;
    if (week < 1) {
        week = iso_weeks(--year);
    } else if (week > iso_weeks(year)) {
        ++year;
        week = 1;
    }
    return number(year) + "年第" + number(week) + "周 " + kWeekdays[weekday(day)];
}

std::string chinese_year(int year) {
    std::string out;
    for (char digit : number(year, 4)) out += digit == '0' ? "〇" : chinese_digits(std::string(1, digit));
    return out;
}

std::string month_day(const LocalDateTime &day) {
    return number(day.month) + "月" + number(day.day) + "日";
}

std::string full_day(const LocalDateTime &day) {
    return number(day.year) + "年" + month_day(day);
}

std::string separated_day(const LocalDateTime &day, const char *separator) {
    return number(day.year, 4) + separator + number(day.month, 2) + separator + number(day.day, 2);
}

std::string short_time(const LocalDateTime &moment) {
    return number(moment.hour, 2) + ":" + number(moment.minute, 2);
}

std::string long_time(const LocalDateTime &moment) {
    return short_time(moment) + ":" + number(moment.second, 2);
}

int twelve_hour(const LocalDateTime &moment) {
    return moment.hour % 12 == 0 ? 12 : moment.hour % 12;
}

std::string period(const LocalDateTime &moment) {
    return moment.hour < 12 ? "上午" : "下午";
}

std::string period_time(const LocalDateTime &moment) {
    return period(moment) + number(twelve_hour(moment)) + ":" + number(moment.minute, 2);
}

std::string spoken_time(const LocalDateTime &moment) {
    const int hour = twelve_hour(moment);
    std::string out = period(moment) + (hour == 2 ? "两" : chinese_number(hour)) + "点";
    if (moment.minute == 30) return out + "半";
    if (moment.minute != 0) out += chinese_number(moment.minute) + "分";
    return out;
}

std::string english_time(const LocalDateTime &moment) {
    return number(twelve_hour(moment)) + ":" + number(moment.minute, 2);
}

std::vector<std::string> times(const LocalDateTime &moment) {
    const bool morning = moment.hour < 12;
    return {short_time(moment),
            long_time(moment),
            number(moment.hour, 2) + number(moment.minute, 2),
            number(moment.hour, 2) + number(moment.minute, 2) + number(moment.second, 2),
            period_time(moment),
            period(moment) + number(twelve_hour(moment)) + "点" + number(moment.minute, 2) + "分",
            spoken_time(moment),
            english_time(moment) + (morning ? " AM" : " PM"),
            english_time(moment) + (morning ? "am" : "pm"),
            number(twelve_hour(moment), 2) + ":" + number(moment.minute, 2) + ":" + number(moment.second, 2) +
                (morning ? " AM" : " PM"),
            separated_day(moment, "-") + " " + long_time(moment),
            full_day(moment) + " " + short_time(moment),
            month_day(moment) + " " + period_time(moment)};
}

std::vector<std::string> weekdays(const LocalDateTime &day) {
    const int index = weekday(day);
    std::vector<std::string> out{kWeekdays[index]};
    if (index == 0) out.push_back("星期天");
    out.push_back(kEnglishWeekdays[index]);
    out.push_back(std::string(kEnglishWeekdays[index]).substr(0, 3));
    return out;
}

std::vector<std::string> date_times(const LocalDateTime &moment) {
    const std::string day = full_day(moment);
    const std::string dashed = separated_day(moment, "-");
    return {day + long_time(moment),
            dashed + " " + long_time(moment),
            day + short_time(moment),
            dashed + " " + short_time(moment),
            separated_day(moment, "/") + " " + long_time(moment),
            day + period_time(moment),
            dashed + "T" + long_time(moment)};
}

std::string lunar_text(const LocalDateTime &day, const LunarCalendar *lunar) {
    if (!lunar || !*lunar) return {};
    std::string text = (*lunar)(day.year, day.month, day.day);
    const std::string first_month = "年正月";
    const size_t at = text.find(first_month);
    if (at != std::string::npos) text.replace(at, first_month.size(), "年一月");
    const std::string leap_first_month = "年闰正月";
    const size_t leap_at = text.find(leap_first_month);
    if (leap_at != std::string::npos) text.replace(leap_at, leap_first_month.size(), "年闰一月");
    return text;
}

std::vector<std::string> command_dates(const LocalDateTime &moment, const LunarCalendar *lunar) {
    LocalDateTime day = moment;
    day.weekday = weekday_of(day.year, day.month, day.day);
    const std::string month = number(day.month, 2);
    const std::string date = number(day.day, 2);
    const std::string weekday_name = kWeekdays[day.weekday];
    std::vector<std::string> out{
        full_day(day),
        separated_day(day, "-"),
        separated_day(day, "/"),
        separated_day(day, "."),
        number(day.year, 4) + month + date,
        number(day.year % 100, 2) + "年" + month_day(day),
        month_day(day),
        month + "-" + date,
        month + date,
        full_day(day) + " " + weekday_name,
        month_day(day) + " " + kShortWeekdays[day.weekday],
        separated_day(day, "-") + " " + std::string(kEnglishWeekdays[day.weekday]).substr(0, 3),
        separated_day(day, "-") + " " + short_time(day),
        month_day(day) + " " + short_time(day),
        chinese_year(day.year) + "年" + chinese_number(day.month) + "月" + chinese_number(day.day) + "日",
        financial_digits(number(day.year, 4)) + "年" + financial_digits(month) + "月" + financial_digits(date) + "日"};
    if (std::string text = lunar_text(day, lunar); !text.empty()) out.push_back(std::move(text));
    out.push_back("今天(" + month_day(day) + ")");
    out.push_back("今天(" + weekday_name + ")");
    out.push_back("今天(" + month_day(day) + " " + weekday_name + ")");
    return out;
}

int day_of_year(const LocalDateTime &day) {
    int ordinal = day.day;
    for (int month = 1; month < day.month; ++month) ordinal += month_days(day.year, month);
    return ordinal;
}

std::string week_progress(const LocalDateTime &day) {
    const int monday_based = (weekday_of(day.year, day.month, day.day) + 6) % 7 + 1;
    int year = day.year;
    int week = (day_of_year(day) - monday_based + 10) / 7;
    if (week < 1) {
        week = iso_weeks(--year);
    } else if (week > iso_weeks(year)) {
        ++year;
        week = 1;
    }
    return "已过" + number(week - 1) + "周/剩" + number(iso_weeks(year) - week + 1) + "周";
}

std::string zodiac(const std::string &lunar) {
    constexpr std::string_view kBranches = "子丑寅卯辰巳午未申酉戌亥";
    constexpr std::string_view kAnimals = "鼠牛虎兔龙蛇马羊猴鸡狗猪";
    constexpr size_t kBytes = 3;
    if (lunar.size() < 2 * kBytes) return {};
    const size_t at = kBranches.find(std::string_view(lunar).substr(kBytes, kBytes));
    if (at == std::string_view::npos) return {};
    return std::string(kAnimals.substr(at, kBytes)) + "年";
}

std::vector<std::string> dates(const LocalDateTime &moment, const LunarCalendar *lunar) {
    std::vector<std::string> out = day_formats(moment, lunar);
    constexpr std::ptrdiff_t kBeforeChineseNumerals = 12;
    out.insert(out.begin() + kBeforeChineseNumerals,
               {separated_day(moment, "-") + " " + short_time(moment), month_day(moment) + " " + short_time(moment)});
    return out;
}

} // namespace

namespace {

enum class Spelled { Initials, Pinyin, English };

constexpr std::string_view kNotACommand = "day";

struct DateKeyword {
    std::string_view typed;
    DateCategory category;
    Spelled spelled;
    const char *word;
};

constexpr DateKeyword kDateKeywords[] = {{"rq", DateCategory::Date, Spelled::Initials, "日期"},
                                         {"riqi", DateCategory::Date, Spelled::Pinyin, "日期"},
                                         {"date", DateCategory::Date, Spelled::English, nullptr},
                                         {"sj", DateCategory::Time, Spelled::Initials, "时间"},
                                         {"shijian", DateCategory::Time, Spelled::Pinyin, "时间"},
                                         {"time", DateCategory::Time, Spelled::English, nullptr},
                                         {"xq", DateCategory::Weekday, Spelled::Initials, "星期"},
                                         {"xingqi", DateCategory::Weekday, Spelled::Pinyin, "星期"},
                                         {"week", DateCategory::Weekday, Spelled::English, nullptr},
                                         {"day", DateCategory::Weekday, Spelled::English, nullptr},
                                         {"rqsj", DateCategory::DateTime, Spelled::Initials, "日期时间"},
                                         {"riqishijian", DateCategory::DateTime, Spelled::Pinyin, "日期时间"},
                                         {"sjrq", DateCategory::DateTime, Spelled::Initials, "时间日期"},
                                         {"shijianriqi", DateCategory::DateTime, Spelled::Pinyin, "时间日期"},
                                         {"datetime", DateCategory::DateTime, Spelled::English, nullptr}};

const DateKeyword *date_entry(std::string_view typed) {
    for (const auto &entry : kDateKeywords) {
        if (entry.typed == typed) return &entry;
    }
    return nullptr;
}

} // namespace

bool is_english_date_keyword(std::string_view keyword) {
    for (const std::string_view english : {"date", "time", "week", "day", "datetime"}) {
        if (keyword == english) return true;
    }
    return false;
}

std::optional<DateCategory> date_keyword(std::string_view keyword) {
    const DateKeyword *entry = date_entry(keyword);
    if (!entry) return std::nullopt;
    return entry->category;
}

std::vector<std::string_view> command_date_keywords(DateCategory category) {
    std::vector<std::string_view> keywords;
    for (const auto &entry : kDateKeywords) {
        if (entry.category == category && entry.typed != kNotACommand) keywords.push_back(entry.typed);
    }
    return keywords;
}

std::optional<DateCategory> date_pinyin_keyword(std::string_view pinyin) {
    const DateKeyword *entry = date_entry(pinyin);
    if (!entry || entry->spelled != Spelled::Pinyin) return std::nullopt;
    return entry->category;
}

const std::vector<DateWord> &date_words() {
    static const std::vector<DateWord> words = [] {
        std::vector<DateWord> out;
        for (const auto &entry : kDateKeywords) {
            if (entry.word) out.push_back({entry.typed.data(), entry.word});
        }
        return out;
    }();
    return words;
}

const char *date_category_label(DateCategory category) {
    switch (category) {
    case DateCategory::Date: return "日期";
    case DateCategory::Time: return "时间";
    case DateCategory::Weekday: return "星期";
    case DateCategory::DateTime: return "日期时间";
    }
    return "";
}

const char *date_category_key(DateCategory category) {
    switch (category) {
    case DateCategory::Date: return "date";
    case DateCategory::Time: return "time";
    case DateCategory::Weekday: return "weekday";
    case DateCategory::DateTime: return "datetime";
    }
    return "";
}

std::optional<DateCategory> date_category_labelled(std::string_view label) {
    for (const auto category :
         {DateCategory::Date, DateCategory::Time, DateCategory::Weekday, DateCategory::DateTime}) {
        if (label == date_category_label(category)) return category;
    }
    return std::nullopt;
}

std::vector<DateFormat> date_time_formats(DateCategory category, const LocalDateTime &moment,
                                          const LunarCalendar *lunar) {
    if (!valid_date(moment.year, moment.month, moment.day)) return {};
    std::vector<std::string> texts;
    switch (category) {
    case DateCategory::Date: texts = dates(moment, lunar); break;
    case DateCategory::Time: texts = times(moment); break;
    case DateCategory::Weekday: texts = weekdays(moment); break;
    case DateCategory::DateTime: texts = date_times(moment); break;
    }
    std::vector<DateFormat> out;
    for (auto &text : texts) out.push_back({static_cast<int>(out.size()), std::move(text)});
    constexpr size_t kDatesWithoutLunar = 17;
    if (category == DateCategory::Date && out.size() == kDatesWithoutLunar) ++out.back().id;
    if (category == DateCategory::Weekday && weekday(moment) != 0) {
        for (size_t i = 1; i < out.size(); ++i) ++out[i].id;
    }
    return out;
}

std::vector<std::string> day_formats(const LocalDateTime &given, const LunarCalendar *lunar) {
    LocalDateTime day = given;
    day.weekday = weekday_of(day.year, day.month, day.day);
    const std::string full = full_day(day);
    const std::string month = number(day.month, 2);
    const std::string date = number(day.day, 2);
    std::vector<std::string> out{
        full,
        separated_day(day, "-"),
        separated_day(day, "/"),
        separated_day(day, "."),
        number(day.year, 4) + month + date,
        number(day.year % 100, 2) + "年" + month_day(day),
        month_day(day),
        month + "-" + date,
        month + date,
        full + " " + kWeekdays[day.weekday],
        month_day(day) + " " + kShortWeekdays[day.weekday],
        separated_day(day, "-") + " " + std::string(kEnglishWeekdays[day.weekday]).substr(0, 3),
        chinese_year(day.year) + "年" + chinese_number(day.month) + "月" + chinese_number(day.day) + "日",
        financial_digits(number(day.year, 4)) + "年" + financial_digits(month) + "月" + financial_digits(date) + "日"};
    if (lunar && *lunar) {
        std::string text = (*lunar)(day.year, day.month, day.day);
        if (!text.empty()) out.push_back(std::move(text));
    }
    out.push_back(iso_week(day));
    return out;
}

std::vector<std::string> command_date_texts(CommandDate command, const LocalDateTime &moment,
                                            const LunarCalendar *lunar) {
    if (!valid_date(moment.year, moment.month, moment.day)) return {};
    LocalDateTime day = moment;
    day.weekday = weekday_of(day.year, day.month, day.day);
    switch (command) {
    case CommandDate::Date: return command_dates(day, lunar);
    case CommandDate::Time: return times(day);
    case CommandDate::Weekday: return weekdays(day);
    case CommandDate::Lunar: {
        const std::string text = lunar_text(day, lunar);
        if (text.empty()) return {};
        return {text, text + " " + kWeekdays[day.weekday], text + " " + kShortWeekdays[day.weekday]};
    }
    case CommandDate::Quarter: return {number(day.year) + "年第" + number((day.month + 2) / 3) + "季度"};
    case CommandDate::DayOfYear: {
        const int passed = day_of_year(day) - 1;
        const int length = leap(day.year) ? 366 : 365;
        return {"已过" + number(passed) + "天/剩" + number(length - passed) + "天"};
    }
    case CommandDate::WeekOfYear: return {week_progress(day)};
    case CommandDate::Zodiac: {
        std::string text = zodiac(lunar_text(day, lunar));
        if (text.empty()) return {};
        return {std::move(text)};
    }
    }
    return {};
}

std::vector<std::string> month_formats(int year, int month) {
    const std::string numeric = number(year, 4);
    const std::string padded = number(month, 2);
    return {number(year) + "年" + number(month) + "月", numeric + "-" + padded, numeric + "/" + padded,
            numeric + "." + padded, chinese_year(year) + "年" + chinese_number(month) + "月"};
}

std::vector<std::string> clock_formats(const LocalDateTime &moment, bool seconds) {
    const std::vector<std::string> all = times(moment);
    if (seconds) return {all[1], all[3], all[9]};
    return {all[0], all[2], all[4], all[5], all[6], all[7], all[8]};
}

std::vector<std::string> instant_formats(const LocalDateTime &moment, bool seconds) {
    const std::string dashed = separated_day(moment, "-") + " " + long_time(moment);
    if (seconds) return {dashed};
    return {dashed, full_day(moment) + " " + short_time(moment), month_day(moment) + " " + period_time(moment)};
}

bool valid_date(int year, int month, int day) {
    return year >= 1 && year <= 9999 && month >= 1 && month <= 12 && day >= 1 && day <= month_days(year, month);
}

} // namespace msime
