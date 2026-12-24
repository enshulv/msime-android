#include "msime/providers/date_time.h"

#include "providers/providers.h"

#include <algorithm>
#include <cstdio>
#include <ctime>

namespace msime {

static std::string pad2(int v) {
    char buf[8];
    std::snprintf(buf, sizeof(buf), "%02d", v);
    return buf;
}

std::vector<LocalCandidate> query_date_time(const std::string &keyword, const LocalDateTime &now) {
    static const char *weekdays[] = {"星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六"};
    static const char *short_weekdays[] = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
    static const char *en_weekdays[] = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
    static const char *en_full_weekdays[] = {"Sunday",   "Monday", "Tuesday", "Wednesday",
                                             "Thursday", "Friday", "Saturday"};
    int wd = std::max(0, std::min(6, now.weekday));
    std::string date = std::to_string(now.year) + "-" + pad2(now.month) + "-" + pad2(now.day);
    std::string cn_date =
        std::to_string(now.year) + "年" + std::to_string(now.month) + "月" + std::to_string(now.day) + "日";
    std::string time = pad2(now.hour) + ":" + pad2(now.minute);
    std::string time_sec = time + ":" + pad2(now.second);
    std::vector<LocalCandidate> out;
    if (keyword == "rq" || keyword == "riqi" || keyword == "date") {
        out.push_back({date, "日期"});
        out.push_back({cn_date, "日期"});
        out.push_back(
            {std::to_string(now.year) + "/" + std::to_string(now.month) + "/" + std::to_string(now.day), "日期"});
    } else if (keyword == "sj" || keyword == "shijian" || keyword == "time") {
        out.push_back({time, "时间"});
        out.push_back({time_sec, "时间"});
        out.push_back({std::to_string(now.hour) + "点" + pad2(now.minute) + "分", "时间"});
    } else if (keyword == "xq" || keyword == "xingqi" || keyword == "week" || keyword == "day") {
        out.push_back({weekdays[wd], "星期"});
        out.push_back({short_weekdays[wd], "星期"});
        out.push_back({en_weekdays[wd], "星期"});
        out.push_back({en_full_weekdays[wd], "星期"});
    } else if (keyword == "rqsj" || keyword == "sjrq" || keyword == "riqishijian" || keyword == "shijianriqi" ||
               keyword == "datetime") {
        out.push_back({date + " " + time, "日期时间"});
        out.push_back({cn_date + " " + time, "日期时间"});
        out.push_back({date + " " + time_sec, "日期时间"});
    }
    return out;
}

namespace providers {

std::vector<Offer> date_time(const Query &query) {
    std::vector<Offer> out;
    if (!quanpin_letters(query) || !query.options.mixed_date_time) return out;
    for (const auto &item : query_date_time(query.composition.keys, query.now))
        out.push_back(Offer{item.text, item.annotation, 0, "", 0});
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
