#include "msime/lookup/rare_reading.h"

namespace msime {

namespace {

constexpr double kRareShare = 0.001;
constexpr double kPenalty = 4.0;

} // namespace

double rare_reading_penalty(size_t chars, int32_t weight, int64_t syllable_total) {
    if (chars != 1 || syllable_total <= 0) return 0.0;
    const bool rare = static_cast<double>(weight) < kRareShare * static_cast<double>(syllable_total);
    return rare ? -kPenalty : 0.0;
}

} // namespace msime
