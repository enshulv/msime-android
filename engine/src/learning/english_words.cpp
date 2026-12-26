#include "learning/english_words.h"

#include "msime/utf8.h"

#include <algorithm>

namespace msime {
namespace learning {

bool add_english_word(const LearningPermit &, UserDictionary &user, const std::string &word, int64_t now) {
    const EntryId id{DictionaryKind::English, to_lower_ascii(word), word};
    const UserWord *known = user.find(id.kind, id.key, id.text);
    if (known && !known->deleted && known->origin != Origin::Learned) return false;
    user.commit({EntryRecord{id, 0, 0, Origin::Added, now}});
    return true;
}

std::vector<const UserWord *> english_words(const UserDictionary &user, const std::string &lower_prefix) {
    std::vector<const UserWord *> out = user.with_prefix(DictionaryKind::English, lower_prefix);
    out.erase(std::remove_if(out.begin(), out.end(),
                             [](const UserWord *word) { return word->deleted || word->origin == Origin::Learned; }),
              out.end());
    return out;
}

} // namespace learning
} // namespace msime
