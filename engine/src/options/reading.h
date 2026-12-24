#pragma once

#include "msime/options.h"

namespace msime {

inline bool changes_reading(const SessionOptions &before, const SessionOptions &after) {
    return before.scheme != after.scheme || before.mode != after.mode || before.shuangpin != after.shuangpin ||
           before.grid != after.grid;
}

} // namespace msime
