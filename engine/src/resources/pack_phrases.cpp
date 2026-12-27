#include "msime/resources/pack_phrases.h"

#include "msime/utf8.h"

#include <charconv>
#include <set>
#include <utility>

namespace msime {

void PackPhrases::replace(std::string_view lines) {
    rows_.clear();
    std::set<std::pair<std::string, std::string>> seen;
    while (!lines.empty()) {
        const size_t end = lines.find('\n');
        const std::string_view line = lines.substr(0, end);
        lines.remove_prefix(end == std::string_view::npos ? lines.size() : end + 1);
        const size_t first = line.find('\t');
        const size_t second = first == std::string_view::npos ? first : line.find('\t', first + 1);
        if (second == std::string_view::npos || first == 0 || second == first + 1) continue;
        PackPhrase row;
        row.code = to_lower_ascii(std::string(line.substr(0, first)));
        row.text = std::string(line.substr(first + 1, second - first - 1));
        std::from_chars(line.data() + second + 1, line.data() + line.size(), row.position);
        if (seen.insert({row.code, row.text}).second) rows_.push_back(std::move(row));
    }
}

} // namespace msime
