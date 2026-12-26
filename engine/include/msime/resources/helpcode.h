#pragma once

#include <string>
#include <unordered_map>
#include <vector>

namespace msime {

// Shape-code (辅助码) table: one character -> 1-2 letter code, e.g. 阿=ek.
// The tables come from MSIME-Windows resources/helpcodes (lantian, ziranma,
// shouyou2_0, shouyouplus, xiaohe, jiajia); see assets/helpcode/NOTICE.md.
class HelpcodeTable {
  public:
    bool load(const std::string &path);
    bool loaded() const { return loaded_; }
    const std::string &code_of(const std::string &character) const;
    size_t size() const { return codes_.size(); }

  private:
    bool loaded_ = false;
    std::unordered_map<std::string, std::string> codes_;
};

struct HelpcodeTables {
    const HelpcodeTable *quanpin = nullptr;
    const HelpcodeTable *shuangpin = nullptr;
};

} // namespace msime
