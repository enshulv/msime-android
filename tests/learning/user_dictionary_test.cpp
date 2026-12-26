#include "msime/learning/user_data.h"
#include "store_support.h"

#include <chrono>
#include <condition_variable>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <mutex>
#include <thread>

using namespace store_test;

namespace {

const std::string kPublished = "# msime user dictionary\nni'hao\t你好呀\t3\nshi'jie\t世界观\n\n";
const std::string kLoaded = "ni'hao|你好呀|3;shi'jie|世界观|1;";

std::string listed(const msime::UserDictionary &words) {
    std::string out;
    for (size_t i = 0; i < words.size(); ++i) {
        out += words.at(i).key + "|" + words.at(i).value + "|" + std::to_string(words.at(i).weight) + ";";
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
        auto data = UserData::open("u", files);
        CHECK(listed(data->words()).empty());
        CHECK(data->import_user_dictionary("user_dict.tsv"));
        CHECK(listed(data->words()) == kLoaded);
    }
    CHECK(!files->has("user_dict.tsv"));
    CHECK(files->files["user_dict.tsv.migrated"] == kPublished);
    CHECK(files->has("u/snapshot.tsv"));
    auto data = UserData::open("u", files);
    CHECK(listed(data->words()) == kLoaded);
    CHECK(data->import_user_dictionary("user_dict.tsv"));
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
    auto data = UserData::open("u", files);
    std::thread first([&data] { CHECK(data->import_user_dictionary("user_dict.tsv")); });
    {
        std::unique_lock<std::mutex> lock(files->mutex);
        files->changed.wait(lock, [&files] { return files->readers > 0; });
    }
    CHECK(data->import_user_dictionary("user_dict.tsv"));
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
                auto data = UserData::open("u", files);
                files->mutations = 0;
                files->crash_at = step;
                files->torn_percent = torn;
                data->import_user_dictionary("user_dict.tsv");
                finished = !files->crashed;
            }
            CHECK(files->files["user_dict.tsv"] == kPublished || files->files["user_dict.tsv.migrated"] == kPublished);
            auto restarted = copy_of(*files);
            {
                auto data = UserData::open("u", restarted);
                CHECK(data->import_user_dictionary("user_dict.tsv"));
                CHECK(listed(data->words()) == kLoaded);
            }
            auto data = UserData::open("u", restarted);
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
        auto data = UserData::open("u", files);
        files->full = true;
        CHECK(!data->import_user_dictionary("user_dict.tsv"));
        CHECK(listed(data->words()) == kLoaded);
        files->full = false;
        data->words().add("ni'hao", "你好呀", 1);
        data->words().add("ni'hao", "新词", 1);
    }
    CHECK(files->files["user_dict.tsv"] == kPublished);
    auto data = UserData::open("u", files);
    CHECK(data->import_user_dictionary("user_dict.tsv"));
    CHECK(data->words().weight_of("ni'hao", "你好呀") == 4);
    CHECK(data->words().weight_of("ni'hao", "新词") == 1);
    CHECK(data->words().weight_of("shi'jie", "世界观") == 1);
    CHECK(data->words().size() == 3);
}

void an_old_file_reappearing_after_the_import_is_not_read_again() {
    auto files = memory();
    files->files["user_dict.tsv"] = kPublished;
    auto data = UserData::open("u", files);
    CHECK(data->import_user_dictionary("user_dict.tsv"));
    data->words().remove_by_value("世界观");
    files->files["user_dict.tsv"] = "a\t旧\t1\n";
    CHECK(data->import_user_dictionary("user_dict.tsv"));
    CHECK(listed(data->words()) == "ni'hao|你好呀|3;");
    CHECK(files->files["user_dict.tsv.migrated"] == kPublished);
}

void unusable_old_lines_are_kept_in_quarantine() {
    auto files = memory();
    const std::string content = "only-one-column\n" + kPublished + "ding\t顶\t10000000\n";
    files->files["user_dict.tsv"] = content;
    auto data = UserData::open("u", files);
    CHECK(data->import_user_dictionary("user_dict.tsv"));
    CHECK(listed(data->words()) == kLoaded + "ding|顶|10000000;");
    CHECK(files->quarantined() == 1);
    CHECK(files->files["u/quarantine/" + files->list("u/quarantine")[0]] == content);
}

void nothing_is_imported_into_data_from_a_newer_version() {
    auto files = memory();
    files->files["user_dict.tsv"] = kPublished;
    files->files["u/journal.tsv"] = line("H\tmsime-userdata\t2\tjournal");
    auto data = UserData::open("u", files);
    CHECK(!data->import_user_dictionary("user_dict.tsv"));
    CHECK(files->files["user_dict.tsv"] == kPublished);
    CHECK(!data->import_quick_phrases("nh\t你好"));
}

void a_missing_old_file_is_nothing_to_do() {
    auto files = memory();
    auto data = UserData::open("u", files);
    CHECK(data->import_user_dictionary("user_dict.tsv"));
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
            auto data = UserData::open("u", files);
            files->mutations = 0;
            files->crash_at = step;
            files->torn_percent = 50;
            stored = data->import_quick_phrases(old);
            finished = !files->crashed;
        }
        auto restarted = copy_of(*files);
        auto data = UserData::open("u", restarted);
        if (stored) CHECK(phrases_of(data->phrases()) == expected);
        CHECK(data->import_quick_phrases(old));
        CHECK(phrases_of(data->phrases()) == expected);
    }
    CHECK(finished);

    auto files = memory();
    auto data = UserData::open("u", files);
    CHECK(data->import_quick_phrases(old));
    data->phrases().remove("a\tb");
    CHECK(data->import_quick_phrases(old));
    CHECK(phrases_of(data->phrases()) == "nh|你好，很高兴认识你;");
}

void changes_survive_a_restart() {
    auto files = memory();
    {
        auto data = UserData::open("u", files);
        data->words().add("ni'hao", "拟好", 1);
        data->words().add("ni'hao", "拟好", 1);
        data->words().pin("ni'hao", "泥蒿");
        data->words().add("", "no reading", 10);
        data->words().add("a", "gone", 1);
        data->words().remove_by_value("gone");
        data->phrases().add("nh", "one");
        data->phrases().add("zz", "two");
        data->phrases().add("qq", "one");
        data->phrases().add("qq", "one");
    }
    auto data = UserData::open("u", files);
    CHECK(listed(data->words()) == "ni'hao|拟好|2;ni'hao|泥蒿|10000000;|no reading|10;");
    CHECK(data->words().lookup("ni'hao").front()->value == "泥蒿");
    CHECK(data->words().lookup_jp("nh").size() == 2);
    const std::string kept = phrases_of(data->phrases());
    CHECK(kept.find("qq|one;") != std::string::npos && kept.find("zz|two;") != std::string::npos);
    CHECK(data->phrases().phrases().size() == 2);
}

void one_directory_has_one_object() {
    namespace fs = std::filesystem;
    fs::remove_all("shared_userdata");
    {
        auto first = UserData::open("shared_userdata");
        auto second = UserData::open("shared_userdata");
        CHECK(first.get() == second.get());
        CHECK(UserData::open("").get() != UserData::open("").get());
    }
    fs::remove_all("shared_userdata");
}

void leaving_flushes_and_compacts_an_oversized_journal() {
    auto files = memory();
    {
        auto data = UserData::open("u", files);
        data->words().add("a", "甲", 1);
    }
    CHECK(!files->synced.empty());
    CHECK(!files->has("u/snapshot.tsv"));
    {
        auto data = UserData::open("u", files);
        data->phrases().add("big", std::string(UserStore::kCompactionBytes, 'x'));
    }
    CHECK(files->has("u/snapshot.tsv"));
    auto data = UserData::open("u", files);
    CHECK(data->words().size() == 1);
    CHECK(data->phrases().phrases().size() == 1);
}

void the_engine_reads_the_published_file_through_the_c_api(const std::string &dict) {
    namespace fs = std::filesystem;
    fs::remove_all("published_userdata");
    fs::remove("published_user.dict.migrated");
    std::ofstream("published_user.dict", std::ios::binary) << kPublished;
    const auto open = [&] {
        MsimeSession *s = msime_create();
        CHECK(msime_init(s, (dict + "/pinyin.dict").c_str(), (dict + "/english.dict").c_str(), "published_userdata") ==
              1);
        msime_set_scheme(s, 0);
        CHECK(msime_import_user_dictionary(s, "published_user.dict") == 1);
        return s;
    };
    MsimeSession *s = open();
    CHECK(msime_user_word_count(s) == 2);
    type_letters(s, "shijie");
    CHECK(has_candidate(s, "世界观"));
    CHECK(msime_pin_candidate(s, "师姐") == 1);
    msime_clear(s);
    type_letters(s, "nihao");
    CHECK(has_candidate(s, "你好呀"));
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_text(s, i)) == "拟好") {
            CHECK(std::string(msime_select(s, i)) == "拟好");
            break;
        }
    }
    CHECK(msime_user_remove_word(s, "你好呀") == 1);
    msime_destroy(s);

    s = open();
    CHECK(msime_user_word_count(s) == 3);
    type_letters(s, "shijie");
    CHECK(std::string(msime_candidate_text(s, 0)) == "师姐");
    msime_destroy(s);
    CHECK(!fs::exists("published_user.dict"));
    fs::remove_all("published_userdata");
    fs::remove("published_user.dict.migrated");
}

} // namespace

int main(int argc, char **argv) {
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
