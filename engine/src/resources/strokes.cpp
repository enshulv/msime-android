#include "msime/resources/strokes.h"

#include "msime/utf8.h"

#include <fstream>
#include <unordered_map>

namespace msime {

namespace {

constexpr const char *kStrokeLetters = "hspnz";

std::unordered_map<char32_t, std::string> &table() {
    static std::unordered_map<char32_t, std::string> instance;
    return instance;
}

} // namespace

bool load_strokes(const std::string &path) {
    std::ifstream in(path);
    std::unordered_map<char32_t, std::string> read;
    std::string line;
    while (std::getline(in, line)) {
        if (!line.empty() && line.back() == '\r') line.pop_back();
        const size_t tab = line.find('\t');
        if (line.empty() || line.front() == '#' || tab == std::string::npos) continue;
        const std::u32string character = utf8_to_utf32(line.substr(0, tab));
        const std::string strokes = line.substr(tab + 1);
        if (character.size() == 1 && is_stroke_prefix(strokes)) read.emplace(character.front(), strokes);
    }
    if (read.empty()) return false;
    table() = std::move(read);
    return true;
}

bool strokes_loaded() {
    return !table().empty();
}

bool is_stroke_prefix(const std::string &strokes) {
    return strokes.find_first_not_of(kStrokeLetters) == std::string::npos;
}

bool starts_with_strokes(const std::string &text, const std::string &prefix) {
    const std::u32string characters = utf8_to_utf32(text);
    if (characters.empty()) return false;
    const auto found = table().find(characters.front());
    return found != table().end() && found->second.compare(0, prefix.size(), prefix) == 0;
}

} // namespace msime
