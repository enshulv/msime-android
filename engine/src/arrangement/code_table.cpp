#include "arrangement/code_table.h"

#include "arrangement/arrangement.h"
#include "arrangement/fixed_positions.h"

#include <algorithm>
#include <string>
#include <unordered_set>

namespace msime {
namespace arrangement {

bool from_code_table(const Candidate &candidate) {
    return candidate.kind == DictionaryKind::Wubi86 || candidate.kind == DictionaryKind::Wubi98 ||
           candidate.kind == DictionaryKind::WubiNewCentury;
}

bool restarts(KeyAction action, const std::vector<Candidate> &candidates) {
    if (action == KeyAction::CommitAndRestart) return true;
    return action == KeyAction::CommitCodeAndRestart && !candidates.empty() && from_code_table(candidates.front());
}

std::vector<Candidate> join_code_and_pinyin(std::vector<Candidate> code, std::vector<Candidate> pinyin,
                                            bool pinyin_first, DictionaryKind own, const Query &query) {
    const std::string &input = query.composition.keys;
    mark_fixed(code, query.resources.user, input, own);
    mark_fixed(pinyin, query.resources.user, input, DictionaryKind::Pinyin);
    std::unordered_set<std::string> coded;
    for (const auto &candidate : code) coded.insert(candidate.text);
    pinyin.erase(std::remove_if(pinyin.begin(), pinyin.end(),
                                [&coded](const Candidate &candidate) { return coded.count(candidate.text) != 0; }),
                 pinyin.end());
    place_fixed(code);
    place_fixed(pinyin);

    std::vector<Candidate> joined = std::move(pinyin_first ? pinyin : code);
    for (auto &candidate : pinyin_first ? code : pinyin) joined.push_back(std::move(candidate));
    if (joined.empty()) {
        Candidate row;
        row.text = query.composition.literal();
        row.key = query.composition.keys;
        row.source = Source::Raw;
        row.consumed_raw = static_cast<int>(query.composition.keys.size());
        joined.push_back(std::move(row));
    }
    return joined;
}

} // namespace arrangement
} // namespace msime
