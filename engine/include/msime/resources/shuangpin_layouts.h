#pragma once

#include "msime/types/shuangpin_profile.h"

#include <map>
#include <string>

namespace msime {

class ShuangpinLayouts {
  public:
    void put(const std::string &id, ShuangpinProfile profile) { profiles_[id] = std::move(profile); }
    void remove(const std::string &id) { profiles_.erase(id); }
    const ShuangpinProfile *find(const std::string &id) const {
        const auto found = profiles_.find(id);
        return found == profiles_.end() ? nullptr : &found->second;
    }

  private:
    std::map<std::string, ShuangpinProfile> profiles_;
};

} // namespace msime
