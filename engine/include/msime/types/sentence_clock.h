#pragma once

#include <chrono>

namespace msime {

using SentenceClock = std::chrono::steady_clock::time_point (*)();

} // namespace msime
