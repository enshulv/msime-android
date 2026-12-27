#include "msime/resources/helpcode.h"

#include "msime/utf8.h"

#include <algorithm>
#include <fstream>

namespace msime {

namespace {

constexpr size_t kCodeLength = 2;

bool is_code(const std::string &code) {
    return !code.empty() && std::all_of(code.begin(), code.end(), [](char ch) { return ch >= 'a' && ch <= 'z'; });
}

} // namespace

bool HelpcodeTable::load(const std::string &path) {
    loaded_ = false;
    codes_.clear();
    std::ifstream in(path);
    if (!in) return false;
    std::string line;
    for (bool first = true; std::getline(in, line); first = false) {
        if (first && line.compare(0, 3, "\xEF\xBB\xBF") == 0) line.erase(0, 3);
        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.empty() || line[0] == '#') continue;
        const size_t eq = line.find('=');
        if (eq == std::string::npos || eq == 0) continue;
        const std::string character = line.substr(0, eq);
        const std::string code = line.substr(eq + 1, kCodeLength);
        if (utf8_char_count(character) != 1 || !is_code(code)) continue;
        codes_[character] = code;
    }
    loaded_ = !codes_.empty();
    return loaded_;
}

const std::string &HelpcodeTable::code_of(const std::string &character) const {
    static const std::string empty;
    auto found = codes_.find(character);
    return found == codes_.end() ? empty : found->second;
}

} // namespace msime
