#include "msime/learning/user_data.h"
#include "store_support.h"

#include <chrono>
#include <cmath>
#include <condition_variable>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <map>
#include <mutex>
#include <thread>

using namespace store_test;

namespace {

const std::string kPublished = "# msime user dictionary\nni'hao'ya\t你好呀\t3\nshi'jie'guan\t世界观\n\n";
const std::string kLoaded = "ni'hao'ya|你好呀|10000;shi'jie'guan|世界观|10000;";

const std::string kPublishedForTheCApi = "# msime user dictionary\nni'hao'ya\t你好鸭\t3\nshi'jie'guan\t世界观\n\n";

void added(UserData &data, const std::string &key, const std::string &text, int64_t units) {
    data.words().commit(
        {EntryRecord{{msime::DictionaryKind::Pinyin, key, text}, units * kWeightUnit, 0, Origin::Added, 0}});
}

void removed(UserData &data, const std::string &key, const std::string &text) {
    data.words().commit({DeleteRecord{{msime::DictionaryKind::Pinyin, key, text}, 0}});
}

LegacyCatalog catalog() {
    static const std::map<std::pair<std::string, std::string>, int64_t> pinyin = {
        {{"shi'jie", "世界"}, 1000}, {{"shi'jie", "师姐"}, 10}, {{"ni'hao", "你好"}, 5000}, {{"xi'an", "西安"}, 70}};
    LegacyCatalog out;
    out.weight = [](msime::DictionaryKind kind, const std::string &key,
                    const std::string &text) -> std::optional<int64_t> {
        if (kind == msime::DictionaryKind::Wubi86 && key == "wqvb" && text == "你好") return 30;
        if (kind == msime::DictionaryKind::Wubi98 && key == "wqvb" && text == "你好") return 40;
        if (kind != msime::DictionaryKind::Pinyin) return std::nullopt;
        const auto found = pinyin.find({key, text});
        if (found == pinyin.end()) return std::nullopt;
        return found->second;
    };
    out.top = [](msime::DictionaryKind, const std::string &key) -> int64_t { return key == "shi'jie" ? 1000 : 0; };
    out.pinyin_readings = [](const std::string &text) {
        std::vector<std::pair<std::string, int64_t>> readings;
        for (const auto &item : pinyin) {
            if (item.first.second == text) readings.emplace_back(item.first.first, item.second);
        }
        return readings;
    };
    return out;
}

void every_legacy_line_is_classified_and_weighed() {
    auto files = memory();
    files->files["user_dict.tsv"] = "shi'jie\t世界\t3\n"
                                    "wqvb\t你好\t2\n"
                                    "s'j\t师姐\t1\n"
                                    "shi\t世界\t1\n"
                                    "ceshi\t不成词\t1\n"
                                    "ce'shi\t测试\t9\n"
                                    "ㄋㄧˇ\t妳\t4\n"
                                    "shi'jie\t师姐\t10000000\n";
    auto data = UserData::open("u", files, {});
    CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
    const msime::UserDictionary &words = data->words();
    const auto weight = [&](msime::DictionaryKind kind, const char *key, const char *text) -> int64_t {
        const msime::UserWord *word = words.find(kind, key, text);
        return word ? word->weight : -1;
    };
    const auto boosted = [](double dictionary, double count) {
        return static_cast<int64_t>(std::llround(dictionary * 100.0 * std::pow(count + 1.0, 2.5))) * kWeightUnit;
    };
    using Kind = msime::DictionaryKind;
    CHECK(weight(Kind::Pinyin, "shi'jie", "世界") == boosted(1000, 3));
    CHECK(weight(Kind::Wubi86, "wqvb", "你好") == boosted(30, 2));
    CHECK(weight(Kind::Wubi98, "wqvb", "你好") == boosted(40, 2));
    CHECK(weight(Kind::Pinyin, "ce'shi", "测试") == 10000 * kWeightUnit);
    CHECK(weight(Kind::Zhuyin, "ㄋㄧˇ", "妳") == 10000 * kWeightUnit);
    CHECK(weight(Kind::Pinyin, "shi'jie", "师姐") == (int64_t{1000000000000} + 10 + 1) * kWeightUnit);
    CHECK(weight(Kind::Pinyin, "ceshi", "不成词") == 10000 * kWeightUnit);
    CHECK(words.find(Kind::Pinyin, "shi", "世界") == nullptr);
    CHECK(words.find(Kind::Pinyin, "shi'jie", "世界")->origin == Origin::Learned);
    CHECK(words.find(Kind::Pinyin, "ce'shi", "测试")->origin == Origin::Added);
    CHECK(files->quarantined() == 0);
    CHECK(data->unimported_legacy_lines() == 0);
}

const std::string kEveryRowThePublishedAppWrote = "=msime\tMsime\t1\n"
                                                  "=github\tGitHub\t3\n"
                                                  "msime\tMsime\t10000000\n"
                                                  "msime\tMSIME\t1\n"
                                                  "=msime\tMSIME\t1\n"
                                                  "jd\tJD\t1\n"
                                                  "wo'men'q\t我们去\t2\n"
                                                  "dz\t我的地址\t1\n"
                                                  "ceshi\t不成词\t1\n"
                                                  "wd\t我的 2 号\t1\n";

void every_well_formed_row_of_the_published_app_is_kept() {
    auto files = memory();
    files->files["user_dict.tsv"] = kEveryRowThePublishedAppWrote;
    auto data = UserData::open("u", files, {});
    CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
    using Kind = msime::DictionaryKind;
    const msime::UserDictionary &words = data->words();
    for (const auto &[kind, key, text] :
         std::initializer_list<std::tuple<Kind, const char *, const char *>>{{Kind::English, "msime", "Msime"},
                                                                             {Kind::English, "msime", "MSIME"},
                                                                             {Kind::English, "github", "GitHub"},
                                                                             {Kind::Pinyin, "msime", "Msime"},
                                                                             {Kind::Pinyin, "msime", "MSIME"},
                                                                             {Kind::Pinyin, "jd", "JD"},
                                                                             {Kind::Pinyin, "wo'men'q", "我们去"},
                                                                             {Kind::Pinyin, "dz", "我的地址"},
                                                                             {Kind::Pinyin, "ceshi", "不成词"},
                                                                             {Kind::Pinyin, "wd", "我的 2 号"}}) {
        const msime::UserWord *word = words.find(kind, key, text);
        CHECK(word != nullptr);
        CHECK(word && word->origin == Origin::Added);
    }
    CHECK(words.size() == 10);
    const msime::UserWord *pinned = words.find(Kind::English, "msime", "Msime");
    const msime::UserWord *other = words.find(Kind::English, "msime", "MSIME");
    CHECK(pinned && other && pinned->weight > other->weight);
    CHECK(data->unimported_legacy_lines() == 0);
    CHECK(files->quarantined() == 0);
}

void broken_old_lines_are_counted_and_the_count_survives_a_restart() {
    auto files = memory();
    files->files["user_dict.tsv"] = "only-one-column\nk\t\t1\n\t空键\t1\na\t带\x01符\t1\ndz\t我的地址\t1\n";
    {
        auto data = UserData::open("u", files, {});
        CHECK(data->unimported_legacy_lines() == 0);
        CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
        CHECK(data->unimported_legacy_lines() == 4);
        CHECK(data->words().size() == 1);
    }
    CHECK(files->quarantined() == 1);
    CHECK(UserData::open("u", files, {})->unimported_legacy_lines() == 4);
}

void rows_an_earlier_build_left_behind_are_brought_back_once() {
    using Kind = msime::DictionaryKind;
    auto files = memory();
    files->files["u/quarantine/user_dict.tsv.0000abcd"] = kEveryRowThePublishedAppWrote + "ni'hao\t你好\t2\n";
    auto data = UserData::open("u", files, {});
    CHECK(data->words().commit(
        {MetaRecord{"migrated-user-dictionary", "1"},
         EntryRecord{{Kind::Pinyin, "=github", "GitHub"}, 3 * kWeightUnit, 0, Origin::Added, 7},
         EntryRecord{{Kind::Pinyin, "wo'men'q", "我们去"}, 20000 * kWeightUnit, 0, Origin::Added, 0},
         DeleteRecord{{Kind::Pinyin, "dz", "我的地址"}, 1}}));
    CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
    const msime::UserDictionary &words = data->words();
    CHECK(words.find(Kind::English, "msime", "Msime") != nullptr);
    CHECK(words.find(Kind::English, "github", "GitHub") != nullptr);
    CHECK(words.find(Kind::Pinyin, "=github", "GitHub") == nullptr);
    CHECK(words.find(Kind::Pinyin, "ceshi", "不成词") != nullptr);
    CHECK(words.find(Kind::Pinyin, "dz", "我的地址")->deleted);
    CHECK(words.find(Kind::Pinyin, "ni'hao", "你好") == nullptr);
    const msime::UserWord *newer = words.find(Kind::Pinyin, "wo'men'q", "我们去");
    CHECK(newer && newer->weight == 20000 * kWeightUnit);
    removed(*data, "ceshi", "不成词");
    CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
    CHECK(words.find(Kind::Pinyin, "ceshi", "不成词")->deleted);
}

void weights_at_the_ceiling_keep_their_order() {
    auto files = memory();
    files->files["user_dict.tsv"] = "ni'hao\t你好\t9000000\nshi'jie\t世界\t8000000\nshi'jie\t师姐\t8000000\n";
    auto data = UserData::open("u", files, {});
    CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
    const auto weight = [&](const char *key, const char *text) {
        return data->words().find(msime::DictionaryKind::Pinyin, key, text)->weight;
    };
    const int64_t ceiling = int64_t{1000000000000} * kWeightUnit;
    CHECK(weight("ni'hao", "你好") == ceiling);
    CHECK(weight("shi'jie", "世界") == ceiling - kWeightUnit);
    CHECK(weight("shi'jie", "师姐") == ceiling - 2 * kWeightUnit);
}

std::string listed(const msime::UserDictionary &words) {
    std::string out;
    for (size_t i = 0; i < words.size(); ++i) {
        out += words.at(i).key + "|" + words.at(i).value + "|" + std::to_string(words.at(i).weight / kWeightUnit) + ";";
    }
    return out;
}

std::string phrases_of(const msime::QuickPhrases &phrases) {
    std::string out;
    for (const auto &phrase : phrases.phrases()) out += phrase.code + "|" + phrase.text + ";";
    return out;
}

void a_published_file_is_imported_and_kept_under_another_name() {
    auto files = memory();
    files->files["user_dict.tsv"] = kPublished;
    {
        auto data = UserData::open("u", files, {});
        CHECK(listed(data->words()).empty());
        CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
        CHECK(listed(data->words()) == kLoaded);
    }
    CHECK(!files->has("user_dict.tsv"));
    CHECK(files->files["user_dict.tsv.migrated"] == kPublished);
    CHECK(files->has("u/snapshot.tsv"));
    auto data = UserData::open("u", files, {});
    CHECK(listed(data->words()) == kLoaded);
    CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
    CHECK(listed(data->words()) == kLoaded);
}

struct HeldImport : MemoryFiles {
    std::mutex mutex;
    std::condition_variable changed;
    int readers = 0;
    bool overlapped = false;

    ReadResult read(const std::string &path, std::string &content) override {
        if (path != "user_dict.tsv") return MemoryFiles::read(path, content);
        std::unique_lock<std::mutex> lock(mutex);
        if (++readers > 1) {
            overlapped = true;
            changed.notify_all();
            return ReadResult::Missing;
        }
        changed.notify_all();
        changed.wait_for(lock, std::chrono::milliseconds(500), [this] { return overlapped; });
        const ReadResult result = MemoryFiles::read(path, content);
        --readers;
        return result;
    }
};

void a_second_import_waits_for_the_first() {
    auto files = std::make_shared<HeldImport>();
    files->files["user_dict.tsv"] = kPublished;
    auto data = UserData::open("u", files, {});
    std::thread first([&data] { CHECK(data->import_user_dictionary("user_dict.tsv", catalog())); });
    {
        std::unique_lock<std::mutex> lock(files->mutex);
        files->changed.wait(lock, [&files] { return files->readers > 0; });
    }
    CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
    first.join();
    CHECK(!files->overlapped);
    CHECK(listed(data->words()) == kLoaded);
}

void an_import_stopped_at_any_step_neither_loses_nor_doubles() {
    bool finished = false;
    for (int step = 0; !finished && step < 30; ++step) {
        for (int torn : {0, 50, 100}) {
            auto files = memory();
            files->files["user_dict.tsv"] = kPublished;
            {
                auto data = UserData::open("u", files, {});
                files->mutations = 0;
                files->crash_at = step;
                files->torn_percent = torn;
                data->import_user_dictionary("user_dict.tsv", catalog());
                finished = !files->crashed;
            }
            CHECK(files->files["user_dict.tsv"] == kPublished || files->files["user_dict.tsv.migrated"] == kPublished);
            auto restarted = copy_of(*files);
            {
                auto data = UserData::open("u", restarted, {});
                CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
                CHECK(listed(data->words()) == kLoaded);
            }
            auto data = UserData::open("u", restarted, {});
            CHECK(listed(data->words()) == kLoaded);
            CHECK(restarted->files["user_dict.tsv.migrated"] == kPublished);
        }
    }
    CHECK(finished);
}

void words_learned_after_a_failed_import_win_over_the_old_file() {
    auto files = memory();
    files->files["user_dict.tsv"] = kPublished;
    {
        auto data = UserData::open("u", files, {});
        files->full = true;
        CHECK(!data->import_user_dictionary("user_dict.tsv", catalog()));
        CHECK(listed(data->words()) == kLoaded);
        files->full = false;
        added(*data, "ni'hao'ya", "你好呀", 4);
        added(*data, "ni'hao", "新词", 1);
    }
    CHECK(files->files["user_dict.tsv"] == kPublished);
    auto data = UserData::open("u", files, {});
    CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
    CHECK(listed(data->words()) == "ni'hao'ya|你好呀|4;ni'hao|新词|1;shi'jie'guan|世界观|10000;");
    CHECK(data->words().size() == 3);
}

void an_old_file_reappearing_after_the_import_is_not_read_again() {
    auto files = memory();
    files->files["user_dict.tsv"] = kPublished;
    auto data = UserData::open("u", files, {});
    CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
    removed(*data, "shi'jie'guan", "世界观");
    files->files["user_dict.tsv"] = "a\t旧\t1\n";
    CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
    CHECK(listed(data->words()) == "ni'hao'ya|你好呀|10000;");
    CHECK(files->files["user_dict.tsv.migrated"] == kPublished);
}

void unusable_old_lines_are_kept_in_quarantine() {
    auto files = memory();
    const std::string content = kPublished + "only-one-column\n";
    files->files["user_dict.tsv"] = content;
    auto data = UserData::open("u", files, {});
    CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
    CHECK(listed(data->words()) == kLoaded);
    CHECK(files->quarantined() == 1);
    CHECK(files->files["u/quarantine/" + files->list("u/quarantine")[0]] == content);
}

void nothing_is_imported_into_data_from_a_newer_version() {
    auto files = memory();
    files->files["user_dict.tsv"] = kPublished;
    files->files["u/journal.tsv"] = line("H\tmsime-userdata\t3\tjournal");
    auto data = UserData::open("u", files, {});
    CHECK(!data->import_user_dictionary("user_dict.tsv", catalog()));
    CHECK(files->files["user_dict.tsv"] == kPublished);
    CHECK(!data->import_quick_phrases("nh\t你好"));
}

void a_missing_old_file_is_nothing_to_do() {
    auto files = memory();
    auto data = UserData::open("u", files, {});
    CHECK(data->import_user_dictionary("user_dict.tsv", catalog()));
    CHECK(data->words().empty());
}

void quick_phrases_are_dropped_by_the_caller_only_once_stored() {
    const std::string old = "nh\t你好，很高兴认识你\nbad line\nx-1\ta\tb\nnh\t你好，很高兴认识你";
    const std::string expected = "nh|你好，很高兴认识你;x-1|a\tb;";
    bool finished = false;
    for (int step = 0; !finished && step < 30; ++step) {
        auto files = memory();
        bool stored = false;
        {
            auto data = UserData::open("u", files, {});
            files->mutations = 0;
            files->crash_at = step;
            files->torn_percent = 50;
            stored = data->import_quick_phrases(old);
            finished = !files->crashed;
        }
        auto restarted = copy_of(*files);
        auto data = UserData::open("u", restarted, {});
        if (stored) CHECK(phrases_of(data->phrases()) == expected);
        CHECK(data->import_quick_phrases(old));
        CHECK(phrases_of(data->phrases()) == expected);
    }
    CHECK(finished);

    auto files = memory();
    auto data = UserData::open("u", files, {});
    CHECK(data->import_quick_phrases(old));
    data->phrases().remove("a\tb");
    CHECK(data->import_quick_phrases(old));
    CHECK(phrases_of(data->phrases()) == "nh|你好，很高兴认识你;");
}

void changes_survive_a_restart() {
    auto files = memory();
    {
        auto data = UserData::open("u", files, {});
        added(*data, "ni'hao", "拟好", 2);
        added(*data, "ni'hao", "泥蒿", 7);
        added(*data, "", "no reading", 10);
        added(*data, "a", "gone", 1);
        removed(*data, "a", "gone");
        data->phrases().add("nh", "one");
        data->phrases().add("zz", "two");
        data->phrases().add("qq", "one");
        data->phrases().add("qq", "one");
    }
    auto data = UserData::open("u", files, {});
    CHECK(listed(data->words()) == "ni'hao|拟好|2;ni'hao|泥蒿|7;|no reading|10;");
    CHECK(data->words().deleted(msime::DictionaryKind::Pinyin, "a", "gone"));
    CHECK(data->words().lookup_jp("nh").size() == 2);
    CHECK(data->phrases().query("qq").size() == 1);
    CHECK(data->phrases().query("nh").size() == 1);
    CHECK(data->phrases().phrases().size() == 3);
}

void one_directory_has_one_object() {
    namespace fs = std::filesystem;
    fs::remove_all("shared_userdata");
    {
        auto first = UserData::open("shared_userdata", {});
        auto second = UserData::open("shared_userdata", {});
        CHECK(first.get() == second.get());
        CHECK(UserData::open("", {}).get() != UserData::open("", {}).get());
    }
    fs::remove_all("shared_userdata");
}

void leaving_flushes_and_compacts_an_oversized_journal() {
    auto files = memory();
    {
        auto data = UserData::open("u", files, {});
        added(*data, "a", "甲", 1);
    }
    CHECK(!files->synced.empty());
    CHECK(!files->has("u/snapshot.tsv"));
    {
        auto data = UserData::open("u", files, {});
        data->phrases().add("big", std::string(UserStore::kCompactionBytes, 'x'));
    }
    CHECK(files->has("u/snapshot.tsv"));
    auto data = UserData::open("u", files, {});
    CHECK(data->words().size() == 1);
    CHECK(data->phrases().phrases().size() == 1);
}

void the_engine_reads_the_published_file_through_the_c_api(const std::string &dict) {
    namespace fs = std::filesystem;
    fs::remove_all("published_userdata");
    fs::remove("published_user.dict.migrated");
    std::ofstream("published_user.dict", std::ios::binary) << kPublishedForTheCApi;
    const auto open = [&] {
        MsimeSession *s = msime_create();
        CHECK(msime_init(s, (dict + "/pinyin.msd").c_str(), (dict + "/english.msd").c_str(), "published_userdata") ==
              1);
        msime_set_scheme(s, 0);
        CHECK(msime_import_user_dictionary(s, "published_user.dict") == 1);
        return s;
    };
    MsimeSession *s = open();
    CHECK(msime_user_word_count(s) == 1);
    type_letters(s, "shijieguan");
    CHECK(has_candidate(s, "世界观"));
    msime_clear(s);
    type_letters(s, "shijie");
    CHECK(msime_pin_candidate(s, "师姐") == 1);
    msime_clear(s);
    type_letters(s, "nihao");
    msime_clear(s);
    type_letters(s, "nihaoya");
    CHECK(has_candidate(s, "你好鸭"));
    msime_clear(s);
    type_letters(s, "nihao");
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_text(s, i)) == "拟好") {
            CHECK(std::string(msime_select(s, i)) == "拟好");
            break;
        }
    }
    CHECK(msime_user_remove_word(s, "你好鸭") == 1);
    msime_destroy(s);

    s = open();
    CHECK(msime_user_word_count(s) == 0);
    type_letters(s, "shijie");
    CHECK(std::string(msime_candidate_text(s, 0)) == "师姐");
    msime_destroy(s);
    CHECK(!fs::exists("published_user.dict"));
    fs::remove_all("published_userdata");
    fs::remove("published_user.dict.migrated");
}

} // namespace

int main(int argc, char **argv) {
    every_legacy_line_is_classified_and_weighed();
    every_well_formed_row_of_the_published_app_is_kept();
    broken_old_lines_are_counted_and_the_count_survives_a_restart();
    rows_an_earlier_build_left_behind_are_brought_back_once();
    weights_at_the_ceiling_keep_their_order();
    a_published_file_is_imported_and_kept_under_another_name();
    an_import_stopped_at_any_step_neither_loses_nor_doubles();
    a_second_import_waits_for_the_first();
    words_learned_after_a_failed_import_win_over_the_old_file();
    an_old_file_reappearing_after_the_import_is_not_read_again();
    unusable_old_lines_are_kept_in_quarantine();
    nothing_is_imported_into_data_from_a_newer_version();
    a_missing_old_file_is_nothing_to_do();
    quick_phrases_are_dropped_by_the_caller_only_once_stored();
    changes_survive_a_restart();
    one_directory_has_one_object();
    leaving_flushes_and_compacts_an_oversized_journal();
    the_engine_reads_the_published_file_through_the_c_api(argc > 1 ? argv[1] : "../../app/src/main/assets/dict");
    return report();
}
