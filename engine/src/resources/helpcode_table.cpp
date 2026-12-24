#include "msime/resources/helpcode.h"

#include "msime/utf8.h"

#include <fstream>

namespace msime {

bool HelpcodeTable::load(const std::string &path) {
    loaded_ = false;
    codes_.clear();
    std::ifstream in(path);
    if (!in) return false;
    std::string line;
    while (std::getline(in, line)) {
        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.empty() || line[0] == '#') continue;
        size_t eq = line.find('=');
        if (eq == std::string::npos || eq == 0 || eq + 1 >= line.size()) continue;
        std::string character = line.substr(0, eq);
        std::string code = to_lower_ascii(line.substr(eq + 1));
        if (code.empty()) continue;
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
