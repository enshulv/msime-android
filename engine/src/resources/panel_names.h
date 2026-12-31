#pragma once

#include <string>
#include <vector>

namespace msime {

struct PanelName {
    char group = 0;
    std::string text;
    std::string name;
    std::vector<std::string> syllables;
    std::vector<std::string> words;
    std::string shape;
    std::string kin;
};

const std::vector<PanelName> &panel_names();
std::string emoji_name(const std::string &emoji);
std::string kaomoji_name(const std::string &text);
std::string symbol_group_of(const std::string &symbol);

} // namespace msime
