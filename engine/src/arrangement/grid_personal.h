#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/options.h"
#include "msime/types/grid_row.h"

#include <cstddef>
#include <vector>

namespace msime {
namespace arrangement {

void move_used_initials(std::vector<GridRow> &rows, const UserDictionary &user, const SessionOptions &options,
                        size_t keys, bool cuts);

} // namespace arrangement
} // namespace msime
