#pragma once

#include <string>
#include <unordered_map>

namespace msime {

struct ShuangpinProfile {
    std::string name;
    std::string display_name;
    std::unordered_map<std::string, std::string> initials;
    std::unordered_map<std::string, std::string> finals;
    std::unordered_map<std::string, std::string> zero_initials;
    std::string former_ve_key = {};
};

} // namespace msime
