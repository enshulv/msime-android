#include "msime/resources/pack_commands.h"

#include <set>
#include <utility>

namespace msime {

namespace {

constexpr size_t kMostCommands = 256;

} // namespace

void PackCommands::replace(std::string_view lines) {
    rows_.clear();
    std::set<std::string> seen;
    while (!lines.empty() && rows_.size() < kMostCommands) {
        const size_t end = lines.find('\n');
        const std::string_view line = lines.substr(0, end);
        lines.remove_prefix(end == std::string_view::npos ? lines.size() : end + 1);
        const size_t first = line.find('\t');
        const size_t second = first == std::string_view::npos ? first : line.find('\t', first + 1);
        if (second == std::string_view::npos || first == 0 || second + 1 == line.size()) continue;
        PackCommand row{std::string(line.substr(0, first)), std::string(line.substr(first + 1, second - first - 1)),
                        std::string(line.substr(second + 1))};
        if (seen.insert(row.trigger).second) rows_.push_back(std::move(row));
    }
}

} // namespace msime
