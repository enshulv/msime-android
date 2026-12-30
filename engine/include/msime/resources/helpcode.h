#pragma once

#include <string>
#include <unordered_map>
#include <vector>

namespace msime {

class HelpcodeTable {
  public:
    bool load(const std::string &path);
    bool loaded() const { return loaded_; }
    const std::string &code_of(const std::string &character) const;
    const std::vector<std::string> &codes_of(const std::string &character) const;
    size_t size() const { return codes_.size(); }

  private:
    bool loaded_ = false;
    std::unordered_map<std::string, std::vector<std::string>> codes_;
};

struct HelpcodeTables {
    const HelpcodeTable *quanpin = nullptr;
    const HelpcodeTable *shuangpin = nullptr;
};

} // namespace msime
