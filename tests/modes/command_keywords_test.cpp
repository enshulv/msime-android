#include "support.h"

#include "msime/date_formats.h"

#include <string_view>
#include <vector>

namespace {

using msime::command_date_keywords;
using msime::DateCategory;
using Keywords = std::vector<std::string_view>;

} // namespace

int main() {
    CHECK(command_date_keywords(DateCategory::Date) == (Keywords{"rq", "riqi", "date"}));
    CHECK(command_date_keywords(DateCategory::Time) == (Keywords{"sj", "shijian", "time"}));
    CHECK(command_date_keywords(DateCategory::Weekday) == (Keywords{"xq", "xingqi", "week"}));
    return report();
}
