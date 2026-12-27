#pragma once

#include <string>
#include <string_view>
#include <vector>

namespace msime {

struct PackCommand {
    std::string trigger;
    std::string title;
    std::string text;
};

class PackCommands {
  public:
    void replace(std::string_view lines);
    const std::vector<PackCommand> &rows() const { return rows_; }

  private:
    std::vector<PackCommand> rows_;
};

} // namespace msime
