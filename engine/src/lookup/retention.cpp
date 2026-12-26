#include "msime/lookup/retention.h"

#include <algorithm>

namespace msime {

namespace {

constexpr size_t kReadings = 8;
constexpr size_t kRestPaths = 4;

void add(std::vector<GridPath> &paths, GridPath path) {
    const bool present = std::any_of(paths.begin(), paths.end(), [&](const GridPath &other) {
        return other.tail_complete == path.tail_complete && other.syllables == path.syllables;
    });
    if (!present) paths.push_back(std::move(path));
}

GridPath joined(std::vector<std::string> head, const GridPath &rest) {
    head.insert(head.end(), rest.syllables.begin(), rest.syllables.end());
    return {std::move(head), rest.tail_complete};
}

} // namespace

std::vector<GridPath>
retained_paths(const std::vector<std::vector<std::string>> &previous_readings, const std::string &codes,
               const std::function<std::vector<GridPath>(const std::string &rest)> &segment_rest) {
    std::vector<GridPath> paths;
    for (size_t i = 0; i < previous_readings.size() && i < kReadings; ++i) {
        std::vector<std::string> head = previous_readings[i];
        if (head.empty()) continue;
        const std::string last = head.back();
        head.pop_back();
        const size_t covered = GridPath{head, true}.covered();
        if (covered >= codes.size()) continue;
        const std::string rest = codes.substr(covered);
        const std::vector<GridPath> endings = segment_rest(rest);
        for (size_t k = 0; k < endings.size() && k < kRestPaths; ++k) add(paths, joined(head, endings[k]));
        if (rest.size() < last.size()) continue;
        head.push_back(last);
        if (rest.size() == last.size()) {
            add(paths, {std::move(head), true});
            continue;
        }
        const std::vector<GridPath> after = segment_rest(rest.substr(last.size()));
        if (!after.empty()) add(paths, joined(head, after.front()));
    }
    return paths;
}

} // namespace msime
