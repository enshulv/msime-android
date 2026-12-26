#pragma once

#include "msime/learning/records.h"
#include "msime/learning/user_state.h"

#include <optional>
#include <string_view>
#include <vector>

namespace msime {
namespace learning {

std::optional<std::vector<Record>> read_snapshot(std::string_view content);

std::vector<Record> merged_changes(const UserState &local, const std::vector<Record> &backup);

} // namespace learning
} // namespace msime
