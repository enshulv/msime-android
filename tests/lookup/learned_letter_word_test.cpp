#include "language_support.h"
#include "lookup/learned_dictionary.h"
#include "msime/learning/user_dictionary.h"

#include <string>
#include <vector>

using namespace msime;

static std::string listed(const std::vector<const WordItem *> &items) {
    std::string out;
    for (const WordItem *item : items) out += (out.empty() ? "" : " ") + item->value;
    return out;
}

int main() {
    write_dictionary("learned_letter_word.msd", {{"a'ban", "阿班", 900}, {"a'ban", "啊板", 300}});
    Dictionary base;
    CHECK(base.load("learned_letter_word.msd"));
    UserDictionary user;
    const auto picked = [&](const std::string &key, const std::string &text, int64_t weight) {
        user.commit({learning::EntryRecord{{DictionaryKind::Pinyin, key, text},
                                           weight * learning::kWeightUnit,
                                           500 * learning::kWeightUnit,
                                           learning::Origin::Learned,
                                           1}});
    };
    picked("a'ban", "A班", 901);
    picked("a'ban", "阿办", 5000);
    picked("a'ban", "abc", 5000);
    picked("a'bei", "A杯", 10);
    picked("a'chu", "A出", 10);
    user.commit({learning::DeleteRecord{{DictionaryKind::Pinyin, "a'chu", "A出"}, 2}});

    LearnedDictionary learned;
    const Dictionary &bound = learned.bind(base, &user, DictionaryKind::Pinyin);
    CHECK(listed(bound.lookup("a'ban")) == "A班 阿班 啊板");
    CHECK(listed(bound.lookup_jp("ab")) == "A班 阿班 啊板 A杯");
    CHECK(bound.has_prefix("a'bei"));
    CHECK(!bound.has_prefix("a'chu"));
    CHECK(listed(bound.lookup("a'chu")) == "");
    CHECK(bound.lookup("a'bei").size() == 1);
    CHECK(bound.lookup("a'bei").front()->score_weight() == 10);
    return report();
}
