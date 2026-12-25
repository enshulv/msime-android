#include "msime/lookup/wubi.h"

#include <cmath>

namespace msime {

namespace {

constexpr size_t kPrefixLimit = 48;
constexpr double kExactBonus = 25.0;
constexpr double kPrefixBonus = 23.0;

} // namespace

std::vector<Candidate> decode_wubi(const std::string &code, const std::string &literal, const Dictionary &wubi) {
    const bool letters = !code.empty() && code.find_first_not_of("abcdefghijklmnopqrstuvwxyz") == std::string::npos;
    std::vector<Candidate> out;
    if (!wubi.loaded() || !letters) return out;
    const int raw_length = static_cast<int>(code.size());
    for (const auto *item : wubi.lookup(code)) {
        double score = std::log10(static_cast<double>(item->weight) + 1.0) + kExactBonus;
        out.push_back(
            Candidate{item->value, item->key, source::kQuanpin, "五笔", score, raw_length, true, item->weight, false});
    }
    for (const auto *item : wubi.lookup_raw_prefix(code, kPrefixLimit)) {
        if (item->key == code) continue;
        double score = std::log10(static_cast<double>(item->weight) + 1.0) + kPrefixBonus;
        out.push_back(
            Candidate{item->value, item->key, source::kPrefix, "五笔", score, raw_length, true, item->weight, false});
    }
    if (out.empty()) {
        out.push_back(Candidate{literal, code, source::kRaw, "", 0.0, raw_length, true, 0, false});
    }
    return out;
}

} // namespace msime
