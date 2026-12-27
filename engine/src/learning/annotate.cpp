#include "learning/annotate.h"

#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>

namespace msime {
namespace learning {

namespace {

constexpr size_t kLongestPiece = 16;
constexpr size_t kLongestAnnotated = 250;

struct Path {
    size_t pieces = 0;
    int64_t weight = 0;
    std::string key;
};

bool better(const Path &a, const Path &b) {
    return a.pieces != b.pieces ? a.pieces < b.pieces : a.weight > b.weight;
}

std::optional<std::pair<std::string, int64_t>> heaviest(const std::string &text, size_t characters,
                                                        const PinyinReadings &readings_of) {
    std::optional<std::pair<std::string, int64_t>> best;
    for (auto &reading : readings_of(text)) {
        if (split_key(reading.first).size() != characters) continue;
        const bool wins =
            !best || reading.second > best->second || (reading.second == best->second && reading.first < best->first);
        if (wins) best = std::move(reading);
    }
    return best;
}

std::optional<std::string> longest_code(const std::string &character, const WubiCodes &codes_of) {
    std::optional<std::string> best;
    for (std::string &code : codes_of(character)) {
        const bool wins = !best || code.size() > best->size() || (code.size() == best->size() && code < *best);
        if (wins) best = std::move(code);
    }
    return best;
}

} // namespace

bool is_han_only(const std::string &word) {
    const std::u32string characters = utf8_to_utf32(word);
    return !characters.empty() && std::all_of(characters.begin(), characters.end(), is_han);
}

std::optional<std::string> annotate_pinyin(const std::string &word, const PinyinReadings &readings_of) {
    const std::u32string characters = utf8_to_utf32(word);
    if (characters.empty() || characters.size() > kLongestAnnotated) return std::nullopt;
    std::vector<std::optional<Path>> best(characters.size() + 1);
    best[0] = Path{};
    for (size_t start = 0; start < characters.size(); ++start) {
        if (!best[start]) continue;
        const size_t longest = std::min(kLongestPiece, characters.size() - start);
        for (size_t length = 1; length <= longest; ++length) {
            const auto reading = heaviest(utf32_to_utf8(characters.substr(start, length)), length, readings_of);
            if (!reading) continue;
            Path path{best[start]->pieces + 1, best[start]->weight + reading->second,
                      start == 0 ? reading->first : best[start]->key + '\'' + reading->first};
            std::optional<Path> &slot = best[start + length];
            if (!slot || better(path, *slot)) slot = std::move(path);
        }
    }
    if (!best.back()) return std::nullopt;
    return best.back()->key;
}

std::optional<std::string> compose_wubi(const std::string &word, const WubiCodes &codes_of) {
    const std::u32string characters = utf8_to_utf32(word);
    if (characters.empty()) return std::nullopt;
    std::vector<std::string> codes;
    for (const char32_t character : characters) {
        auto code = longest_code(utf32_to_utf8(std::u32string(1, character)), codes_of);
        if (!code) return std::nullopt;
        codes.push_back(std::move(*code));
    }
    const auto head = [&](size_t index, size_t length) { return codes[index].substr(0, length); };
    switch (codes.size()) {
    case 1: return codes[0];
    case 2: return head(0, 2) + head(1, 2);
    case 3: return head(0, 1) + head(1, 1) + head(2, 2);
    default: return head(0, 1) + head(1, 1) + head(2, 1) + head(codes.size() - 1, 1);
    }
}

} // namespace learning
} // namespace msime
