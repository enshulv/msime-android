#pragma once

#include "msime/types/grid_reading.h"

#include <functional>
#include <string>
#include <vector>

namespace msime {

std::vector<GridPath> retained_paths(const std::vector<std::vector<std::string>> &previous_readings,
                                     const std::string &codes,
                                     const std::function<std::vector<GridPath>(const std::string &rest)> &segment_rest);

} // namespace msime
