#pragma once

#include <cstddef>
#include <cstdint>

namespace msime {

double rare_reading_penalty(size_t chars, int32_t weight, int64_t syllable_total);

} // namespace msime
