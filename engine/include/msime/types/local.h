#pragma once

#include <functional>
#include <string>

namespace msime {

using LunarCalendar = std::function<std::string(int year, int month, int day)>;

struct PlatformServices {
    LunarCalendar lunar;
    std::function<bool(const std::string &text)> displayable;
};

struct DateFormat {
    int id = 0;
    std::string text;
};

struct LocalCandidate {
    std::string text;
    std::string annotation;
};

struct LocalDateTime {
    int year = 0;
    int month = 0;
    int day = 0;
    int hour = 0;
    int minute = 0;
    int second = 0;
    int weekday = 0; // 0 = Sunday
};

} // namespace msime
