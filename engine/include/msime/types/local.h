#pragma once

#include <functional>
#include <string>

namespace msime {

using LunarCalendar = std::function<std::string(int year, int month, int day)>;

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
