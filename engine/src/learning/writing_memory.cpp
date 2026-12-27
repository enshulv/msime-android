#include "learning/writing_memory.h"

namespace msime {
namespace learning {

namespace {

constexpr const char *kScope = "writing";

std::string id_of(const Candidate &candidate) {
    if (candidate.key.empty()) return {};
    return candidate.key + ' ' + (candidate.word.empty() ? candidate.text : candidate.word);
}

void store(UserDictionary &user, const Candidate &candidate, const std::string &writing) {
    const std::string id = id_of(candidate);
    if (id.empty() || remembered_writing(user, candidate) == writing) return;
    user.commit({SlotRecord{kScope, id, writing}});
}

} // namespace

std::string remembered_writing(const UserDictionary &user, const Candidate &candidate) {
    const std::string id = id_of(candidate);
    const std::string *found = id.empty() ? nullptr : user.slot(kScope, id);
    return found ? *found : std::string();
}

void remember_writing(const LearningPermit &, UserDictionary &user, const Candidate &candidate,
                      const std::string &writing) {
    store(user, candidate, writing);
}

void forget_writing(UserDictionary &user, const Candidate &candidate) {
    store(user, candidate, {});
}

} // namespace learning
} // namespace msime
