#include "learning/selection.h"

#include <algorithm>
#include <iterator>

namespace msime {
namespace learning {

namespace {

constexpr int32_t kAddedWordWeight = 10;

const char *const kLearnable[] = {source::kQuanpin, source::kJianpin,    source::kFuzzy, source::kSentence,
                                  source::kPrefix,  source::kCompletion, source::kUser,  source::kNineKey};
const char *const kOther[] = {source::kEnglish, source::kRaw,      source::kSymbol,      source::kEmoji,
                              source::kKaomoji, source::kDateTime, source::kQuickPhrase, source::kVMode};

bool listed(const char *const *first, const char *const *last, const std::string &source) {
    return std::any_of(first, last, [&](const char *id) { return source == id; });
}

std::string key_of(const Candidate &candidate, const std::string &raw) {
    return candidate.key.empty() ? raw : candidate.key;
}

} // namespace

bool is_builtin_source(const std::string &source) {
    return listed(std::begin(kLearnable), std::end(kLearnable), source) ||
           listed(std::begin(kOther), std::end(kOther), source);
}

void record_selection(UserDictionary &user, const Candidate &candidate, const std::string &raw) {
    if (!listed(std::begin(kLearnable), std::end(kLearnable), candidate.source)) return;
    user.add(key_of(candidate, raw), candidate.text, 1);
    user.save_deferred();
}

bool pin_listed(UserDictionary &user, const std::vector<Candidate> &candidates, const std::string &text,
                const std::string &raw) {
    for (const auto &candidate : candidates) {
        if (candidate.text != text) continue;
        user.pin(key_of(candidate, raw), candidate.text);
        user.save();
        return true;
    }
    return false;
}

bool remove_word(UserDictionary &user, const std::string &text) {
    if (!user.remove_by_value(text)) return false;
    user.save();
    return true;
}

void add_word(UserDictionary &user, const std::string &key, const std::string &text) {
    user.add(key, text, kAddedWordWeight);
    user.save();
}

} // namespace learning
} // namespace msime
