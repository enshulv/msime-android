#include "msime/learning/files.h"
#include "msime/learning/user_store.h"
#include "support.h"

#include <filesystem>
#include <fstream>
#include <map>
#include <set>
#include <sstream>

namespace fs = std::filesystem;
using msime::DictionaryKind;

namespace {

constexpr int64_t kPinnedInOldFiles = 10000000;

const std::map<std::string, std::string> kKeyedByReadingNow = {{"nihon", "にほん"}, {"sakura", "さくら"}};

using Word = std::pair<std::string, std::string>;

struct Old {
    std::map<Word, int64_t> words;
    std::set<Word> removed;
    std::map<Word, int64_t> phrases;
};

std::string now_keyed(const std::string &key) {
    const auto found = kKeyedByReadingNow.find(key);
    return found == kKeyedByReadingNow.end() ? key : found->second;
}

Old read_old(const std::vector<std::string> &paths) {
    Old old;
    for (const auto &path : paths) {
        std::ifstream in(path);
        for (std::string line; std::getline(in, line);) {
            std::vector<std::string> fields;
            std::istringstream stream(line);
            for (std::string field; std::getline(stream, field, '\t');) fields.push_back(field);
            if (!fields.empty() && fields[0].find_first_not_of("0123456789") == std::string::npos) {
                fields.erase(fields.begin());
            }
            if (fields.size() < 4) continue;
            if (fields[0] == "entry") {
                const Word word{now_keyed(fields[2]), fields[3]};
                old.words[word] = std::stoll(fields[4]);
                old.removed.erase(word);
            } else if (fields[0] == "remove") {
                const Word word{now_keyed(fields[2]), fields[3]};
                old.words.erase(word);
                old.removed.insert(word);
            } else if (fields[0] == "phrase") {
                old.phrases[{fields[1], fields[2]}] = std::stoll(fields[3]);
            }
        }
    }
    return old;
}

void carried_over(const std::string &dict, const std::string &from, const std::vector<std::string> &names) {
    fs::remove_all("upgraded_userdata");
    fs::create_directories("upgraded_userdata");
    std::vector<std::string> paths;
    for (const auto &name : names) {
        fs::copy_file(from + name, "upgraded_userdata/" + name);
        paths.push_back(from + name);
    }
    const Old old = read_old(paths);
    CHECK(!old.words.empty());

    MsimeSession *s = msime_create();
    CHECK(msime_init(s, (dict + "/pinyin.msd").c_str(), (dict + "/english.msd").c_str(), "upgraded_userdata") == 1);
    CHECK(msime_load_wubi_dict(s, (dict + "/wubi86.msd").c_str()) == 1);
    CHECK(msime_load_zhuyin_dict(s, (dict + "/zhuyin.msd").c_str()) == 1);
    type_letters(s, "a");
    msime_destroy(s);

    const msime::learning::UserStore store("upgraded_userdata", msime::learning::system_files());
    std::set<Word> words;
    std::set<Word> raised;
    for (const auto &item : store.state().entries()) {
        const auto &entry = item.second;
        const Word word{entry.id.key, entry.id.text};
        words.insert(word);
        if (entry.weight > entry.dictionary_weight) raised.insert(word);
        if (entry.id.kind == DictionaryKind::Pinyin || entry.id.kind == DictionaryKind::Zhuyin) {
            CHECK(entry.weight > entry.dictionary_weight);
        }
    }
    for (const auto &word : old.removed) {
        for (int kind = 0; kind <= static_cast<int>(DictionaryKind::Zhuyin); ++kind) {
            CHECK(!store.state().deleted({static_cast<DictionaryKind>(kind), word.first, word.second}));
        }
    }
    std::set<Word> expected;
    for (const auto &item : old.words) {
        expected.insert(item.first);
        if (!words.count(item.first))
            std::printf("MISSING %s %s\n", item.first.first.c_str(), item.first.second.c_str());
        if (item.second == kPinnedInOldFiles) CHECK(raised.count(item.first) == 1);
    }
    CHECK(words == expected);
    std::map<Word, int64_t> phrases;
    for (const auto &item : store.state().phrases()) phrases[{item.second.code, item.second.text}] = item.second.weight;
    CHECK(phrases == old.phrases);
    fs::remove_all("upgraded_userdata");
}

} // namespace

int main(int argc, char **argv) {
    const std::string dict = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
    const std::string fixtures = MSIME_FIXTURE_DIR;
    carried_over(dict, fixtures + "/published_userdata/", {"journal.tsv"});
    carried_over(dict, fixtures + "/main-store/", {"snapshot.tsv", "journal.prev.tsv", "journal.tsv"});
    carried_over(dict, fixtures + "/main-schemes/", {"journal.tsv"});

    fs::remove_all("upgraded_userdata");
    fs::create_directories("upgraded_userdata");
    fs::copy_file(fixtures + "/published_userdata/journal.tsv", "upgraded_userdata/journal.tsv");
    MsimeSession *s = msime_create();
    CHECK(msime_init(s, (dict + "/pinyin.msd").c_str(), (dict + "/english.msd").c_str(), "upgraded_userdata") == 1);
    msime_set_scheme(s, 0);
    CHECK(msime_quick_phrase_count(s) == 1);
    const auto first = [&](const std::string &letters) {
        msime_clear(s);
        type_letters(s, letters);
        return msime_candidate_count(s) ? std::string(msime_candidate_text(s, 0)) : std::string();
    };
    CHECK(first("shijie") == "时节");
    CHECK(first("gongshi") == "攻势");
    CHECK(first("bvbq") == "phrasehello");
    CHECK(msime_load_wubi_dict(s, (dict + "/wubi86.msd").c_str()) == 1);
    msime_set_scheme(s, 3);
    CHECK(first("khlg") == "跑车");
    msime_destroy(s);
    fs::remove_all("upgraded_userdata");
    return report();
}
