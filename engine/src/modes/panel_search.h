#pragma once

#include "msime/options.h"
#include "msime/types/mode_guide.h"

#include <cstddef>
#include <string>
#include <string_view>
#include <vector>

namespace msime {

struct PanelHit {
    std::string text;
    std::string name;
    bool akin = false;
};

std::vector<PanelHit> panel_search(const SessionOptions &options, Guide group, std::string_view typed, size_t limit);

} // namespace msime
