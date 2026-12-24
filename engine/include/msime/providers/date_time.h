#pragma once

#include "msime/types/local.h"

#include <string>
#include <vector>

namespace msime {

// Returns candidates for keywords rq/riqi/date, sj/shijian/time, xq/xingqi/week,
// rqsj/riqishijian/datetime; empty when the keyword is not a date-time trigger.
std::vector<LocalCandidate> query_date_time(const std::string &keyword, const LocalDateTime &now);

LocalDateTime local_now();

} // namespace msime
