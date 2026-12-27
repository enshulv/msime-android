#pragma once

#include "msime/types/local.h"

#include <string>
#include <vector>

namespace msime {

std::vector<LocalCandidate> query_date_time(const std::string &keyword, const LocalDateTime &now,
                                            const LunarCalendar *lunar = nullptr);

LocalDateTime local_now();

} // namespace msime
