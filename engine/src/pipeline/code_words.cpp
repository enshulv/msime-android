#include "pipeline/code_words.h"

#include "lookup/learned_dictionary.h"
#include "msime/lookup/wubi.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>

namespace msime {
namespace pipeline {

bool add_code_word(UserDictionary &user, const Dictionary &table, const std::string &code, const std::string &text,
                   int64_t now) {
    if (!is_wubi_code(code) || text.empty() || !is_plain_text(text)) return false;
    const DictionaryKind kind = wubi_kind(table);
    LearnedDictionary learned;
    int64_t weight = UserDictionary::kAddedWeight * learning::kWeightUnit;
    for (const WordItem *item : learned.bind(table, &user, kind).lookup(code)) {
        if (item->value == text) continue;
        const auto current = static_cast<int64_t>(std::llround(item->score_weight() * learning::kWeightUnit));
        weight = std::max(weight, current + learning::kWeightUnit);
    }
    user.commit({learning::EntryRecord{{kind, code, text}, weight, 0, learning::Origin::Added, now}});
    user.save();
    return true;
}

} // namespace pipeline
} // namespace msime
