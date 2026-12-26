#include "../learning/store_support.h"
#include "../msd_writer.h"
#include "../support.h"

#include "arrangement/arrangement.h"
#include "arrangement/english.h"
#include "learning/english_words.h"
#include "msime/learning/user_data.h"
#include "msime/resources/dictionary.h"
#include "msime/session.h"
#include "msime/utf8.h"

#include <string>
#include <vector>

using msime::Candidate;
using msime::Dictionary;
using msime::DictionaryKind;
using msime::UserDictionary;
using msime::WordItem;
using msime::learning::EntryId;
using msime::learning::Origin;
using msime::learning::Record;

namespace {

Candidate candidate_of(const std::string &text, const std::string &key, int32_t weight, size_t consumed,
                       const UserDictionary &user) {
    Candidate candidate;
    candidate.text = text;
    candidate.key = key;
    candidate.source = msime::Source::English;
    candidate.consumed_raw = static_cast<int>(consumed);
    candidate.weight = weight;
    candidate.score =
        static_cast<double>(user.effective(DictionaryKind::English, key, text, weight)) / msime::learning::kWeightUnit;
    return candidate;
}

std::vector<Candidate> from_every_word(const Dictionary &english, const UserDictionary &user,
                                       const std::string &typed) {
    const std::string lower = msime::to_lower_ascii(typed);
    std::vector<Candidate> all;
    for (const WordItem &item : english.words_with_prefix(lower)) {
        all.push_back(candidate_of(item.value, item.key, item.weight, typed.size(), user));
    }
    for (const msime::UserWord *word : msime::learning::english_words(user, lower)) {
        all.push_back(candidate_of(word->value, word->key, 0, typed.size(), user));
        all.back().is_user = true;
    }
    if (english.phrases()) {
        for (const auto &found : english.phrases()->matching(lower, 1000)) {
            all.push_back(candidate_of(found.text, found.letters, 0, typed.size(), user));
            all.back().source = msime::Source::EnglishPhrase;
            all.back().score = 0.0;
        }
    }
    msime::arrangement::apply_learned(all, &user);
    msime::arrangement::arrange_english(all, typed);
    return all;
}

std::string shown(const std::vector<Candidate> &candidates) {
    std::string out;
    for (const Candidate &c : candidates) {
        out += c.text + '\t' + c.key + '\t' + std::to_string(c.weight) + (c.is_user ? "\tuser\n" : "\n");
    }
    return out;
}

struct Typing {
    const Dictionary &english;
    UserDictionary &user;
    msime::Session session;

    Typing(const Dictionary &words, UserDictionary &learned) : english(words), user(learned) {
        session.set_english_dictionary(&english);
        session.set_user_dictionary(&user);
        msime::SessionOptions options = session.options();
        options.mode = msime::InputMode::English;
        session.set_options(options);
    }

    std::vector<Candidate> type(const std::string &typed) {
        session.clear_composition();
        for (char letter : typed) session.input_letter(letter);
        return session.candidates();
    }

    void matches(const std::string &typed) {
        const std::string actual = shown(type(typed));
        const std::string expected = shown(from_every_word(english, user, typed));
        if (actual != expected) std::printf("differs for %s\n", typed.c_str());
        CHECK(actual == expected);
    }

    bool lists(const std::string &typed, const std::string &text) {
        for (const Candidate &c : type(typed)) {
            if (c.text == text) return true;
        }
        return false;
    }
};

std::vector<std::string> prefixes() {
    std::vector<std::string> out;
    for (char letter = 'a'; letter <= 'z'; ++letter) out.push_back(std::string(1, letter));
    for (const char *two : {"co", "st", "in", "re", "th", "sq", "de", "pr"}) out.push_back(two);
    for (const char *cased : {"S", "St", "ST", "C", "Co", "CO"}) out.push_back(cased);
    return out;
}

void check_all(Typing &typing) {
    for (const std::string &typed : prefixes()) typing.matches(typed);
}

Record entry(const WordItem &item, int64_t weight, Origin origin) {
    return msime::learning::EntryRecord{
        {DictionaryKind::English, item.key, item.value}, weight, item.weight * msime::learning::kWeightUnit, origin, 1};
}

} // namespace

int main(int argc, char **argv) {
    CHECK(argc > 1);
    Dictionary english;
    CHECK(english.load(std::string(argv[1]) + "/english.msd"));
    auto data = msime::learning::UserData::open("u", store_test::memory(), msime::learning::LegacyCatalog{});
    UserDictionary &user = data->words();
    Typing typing(english, user);
    check_all(typing);
    CHECK(typing.type("s").size() == 1000);

    const std::vector<WordItem> under_s = english.words_with_prefix("s");
    CHECK(under_s.size() > 3000);
    const WordItem learned = under_s[under_s.size() - 1];
    const WordItem pinned = under_s[under_s.size() - 2];
    const WordItem demoted = under_s[3];
    const WordItem next_in_line = under_s[1500];
    CHECK(!typing.lists("s", learned.value));
    CHECK(!typing.lists("s", pinned.value));

    constexpr int64_t unit = msime::learning::kWeightUnit;
    CHECK(user.commit({entry(learned, 3000000000 * unit, Origin::Added)}));
    CHECK(typing.lists("s", learned.value));
    typing.matches("s");

    msime::learning::EntryRecord pin{{DictionaryKind::English, pinned.key, pinned.value},
                                     1000000000000 * unit,
                                     pinned.weight * unit,
                                     Origin::Added,
                                     1};
    CHECK(user.commit({Record{pin}}));
    CHECK(typing.type("s")[0].text == pinned.value || typing.type("s")[1].text == pinned.value);
    typing.matches("s");

    CHECK(user.commit({entry(demoted, 1, Origin::Edited)}));
    CHECK(!typing.lists("s", demoted.value));
    typing.matches("s");

    std::vector<Record> deletions;
    for (size_t i = 0; i < 900; i += 3) {
        deletions.push_back(
            msime::learning::DeleteRecord{{DictionaryKind::English, under_s[i].key, under_s[i].value}, 1});
    }
    CHECK(!typing.lists("s", next_in_line.value));
    CHECK(user.commit(deletions));
    CHECK(!typing.lists("s", under_s[0].value));
    typing.matches("s");

    CHECK(user.commit(
        {Record{msime::learning::EntryRecord{{DictionaryKind::English, "szzyzx", "Szzyzx"}, 0, 0, Origin::Added, 1}}}));
    CHECK(typing.lists("szzy", "Szzyzx"));
    typing.matches("szzy");
    check_all(typing);
    std::vector<msd_writer::Record> records{{"s", under_s[5].value, 1, ""}, {"s", "s s", 1, ""}};
    for (int i = 0; i < 1100; ++i) {
        const std::string tail{static_cast<char>('a' + i / 26 % 26), static_cast<char>('a' + i % 26),
                               static_cast<char>('a' + i / 676)};
        records.push_back({"s" + tail, "s " + tail, 1, ""});
    }
    const std::string path = std::string(argv[0]) + "_phrases.msd";
    CHECK(msd_writer::write(path, records));
    auto phrases = std::make_shared<msime::EnglishPhrases>();
    CHECK(phrases->load(path));
    english.use_phrases(phrases);
    CHECK(typing.type("s").size() > 1900);
    check_all(typing);
    std::remove(path.c_str());
    return report();
}
