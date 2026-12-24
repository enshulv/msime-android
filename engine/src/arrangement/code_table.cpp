#include "arrangement/code_table.h"

#include "arrangement/arrangement.h"

#include <algorithm>
#include <string>
#include <unordered_map>
#include <unordered_set>

namespace msime {
namespace arrangement {

namespace {

void raise_pinned(std::vector<Candidate> &candidates, const UserDictionary *user) {
    if (!user || user->empty()) return;
    std::unordered_map<std::string, std::vector<size_t>> places;
    for (size_t i = 0; i < candidates.size(); ++i) places[candidates[i].key].push_back(i);
    const auto pinned = [user](const Candidate &candidate) {
        return user->weight_of(candidate.key, candidate.text) >= UserDictionary::kPinnedWeight;
    };
    for (const auto &entry : places) {
        std::vector<Candidate> same_code;
        for (size_t i : entry.second) same_code.push_back(candidates[i]);
        std::stable_partition(same_code.begin(), same_code.end(), pinned);
        for (size_t n = 0; n < entry.second.size(); ++n) candidates[entry.second[n]] = std::move(same_code[n]);
    }
}

} // namespace

bool restarts(KeyAction action, const std::vector<Candidate> &candidates) {
    if (action == KeyAction::CommitAndRestart) return true;
    return action == KeyAction::CommitCodeAndRestart && !candidates.empty() &&
           candidates.front().source == source::kWubi;
}

std::vector<Candidate> join_code_and_pinyin(std::vector<Candidate> code, std::vector<Candidate> pinyin,
                                            bool pinyin_first, const Query &query) {
    raise_pinned(code, query.resources.user);
    std::unordered_set<std::string> coded;
    for (const auto &candidate : code) coded.insert(candidate.text);
    pinyin.erase(std::remove_if(pinyin.begin(), pinyin.end(),
                                [&coded](const Candidate &candidate) { return coded.count(candidate.text) != 0; }),
                 pinyin.end());

    std::vector<Candidate> joined = std::move(pinyin_first ? pinyin : code);
    for (auto &candidate : pinyin_first ? code : pinyin) joined.push_back(std::move(candidate));
    if (joined.empty()) {
        joined.push_back(Candidate{query.composition.literal(), query.composition.keys, source::kRaw, "", 0.0,
                                   static_cast<int>(query.composition.keys.size()), true, 0, false});
    }
    return joined;
}

} // namespace arrangement
} // namespace msime
