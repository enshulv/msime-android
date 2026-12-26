#include "learning/english_words.h"

#include "msime/utf8.h"

namespace msime {
namespace learning {

namespace {

constexpr char kEnglishKey = '=';

std::string key_of(const std::string &lower) {
    return kEnglishKey + lower;
}

} // namespace

bool add_english_word(UserDictionary &user, const std::string &word) {
    const std::string key = key_of(to_lower_ascii(word));
    if (user.weight_of(key, word) > 0 || !user.add(key, word, 1)) return false;
    user.save();
    return true;
}

std::vector<std::string> english_words(const UserDictionary &user, const std::string &lower_prefix) {
    const std::string prefix = key_of(lower_prefix);
    std::vector<std::string> out;
    for (size_t i = 0; i < user.size(); ++i) {
        if (starts_with(user.at(i).key, prefix)) out.push_back(user.at(i).value);
    }
    return out;
}

} // namespace learning
} // namespace msime
