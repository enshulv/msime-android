#pragma once

#include <memory>
#include <optional>
#include <string>
#include <string_view>
#include <utility>
#include <vector>

namespace msime {
namespace neural {

struct Json {
    enum class Kind { Null, Boolean, Number, String, Array, Object };
    Kind kind = Kind::Null;
    bool boolean = false;
    double number = 0;
    std::string string;
    std::vector<Json> items;
    std::vector<std::pair<std::string, Json>> members;

    const Json *find(std::string_view key) const;
    std::optional<size_t> index() const;
};

std::optional<Json> parse_json(std::string_view text);

} // namespace neural
} // namespace msime
