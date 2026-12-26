#include "msime/providers/date_time.h"

#include "msime/date_formats.h"
#include "providers/providers.h"

#include <ctime>

namespace msime {

std::vector<LocalCandidate> query_date_time(const std::string &keyword, const LocalDateTime &now,
                                            const LunarCalendar *lunar) {
    std::vector<LocalCandidate> out;
    const std::optional<DateCategory> category = date_keyword(keyword);
    if (!category) return out;
    for (auto &text : date_time_formats(*category, now, lunar)) {
        out.push_back({std::move(text), date_category_label(*category)});
    }
    return out;
}

namespace providers {

namespace {

constexpr size_t kMixedDateFormats = 3;

} // namespace

std::vector<Offer> date_time(const Query &query, const Spelling &spelling) {
    std::vector<Offer> out;
    if (!query.options.mixed_date_time) return out;
    std::vector<LocalCandidate> formats = query_date_time(spelling.letters, query.now, query.resources.lunar);
    if (formats.empty()) formats = query_date_time(spelling.full, query.now, query.resources.lunar);
    for (const auto &item : formats) {
        if (out.size() >= kMixedDateFormats) break;
        out.push_back(Offer{item.text, item.annotation, 0, "", 0});
    }
    return out;
}

} // namespace providers

LocalDateTime local_now() {
    LocalDateTime dt;
    std::time_t now = std::time(nullptr);
    std::tm tm{};
#if defined(_WIN32)
    localtime_s(&tm, &now);
#else
    localtime_r(&now, &tm);
#endif
    dt.year = tm.tm_year + 1900;
    dt.month = tm.tm_mon + 1;
    dt.day = tm.tm_mday;
    dt.hour = tm.tm_hour;
    dt.minute = tm.tm_min;
    dt.second = tm.tm_sec;
    dt.weekday = tm.tm_wday;
    return dt;
}

} // namespace msime
