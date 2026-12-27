#include "learning/seed_import.h"
#include "learning/selection.h"
#include "msime/learning/user_data.h"
#include "pipeline/learning_ops.h"
#include "store_support.h"

#include <chrono>
#include <condition_variable>
#include <ctime>
#include <functional>
#include <memory>
#include <mutex>
#include <random>
#include <string>
#include <thread>
#include <vector>

using namespace msime::learning;
using namespace store_test;

namespace {

constexpr auto kPinyin = msime::DictionaryKind::Pinyin;
constexpr auto kLatin = msime::DictionaryKind::Latin;

SeedWord seed(const std::string &key, const std::string &text, int32_t weight, msime::DictionaryKind kind = kPinyin) {
    return {kind, key, text, weight, false, {}};
}

std::shared_ptr<const SeedBlock> block(std::vector<SeedWord> words) {
    return std::make_shared<const SeedBlock>(std::move(words));
}

std::string listed(const std::vector<const SeedWord *> &words) {
    std::string out;
    for (const SeedWord *word : words) out += word->text + "/" + std::to_string(word->weight) + ";";
    return out;
}

void words_survive_their_file_and_a_damaged_line_costs_only_itself() {
    std::string content =
        encode_seed_words({seed("shui'shan", "水杉", 10), seed("q'ban", "Q版", 30, kLatin), seed("ni", "你\\", 1)});
    std::vector<SeedWord> read = decode_seed_words(content);
    CHECK(read.size() == 3);
    CHECK(read[0].key == "shui'shan" && read[0].text == "水杉" && read[0].weight == 10);
    CHECK(read[1].kind == kLatin);
    CHECK(read[2].text == "你\\");

    content[content.find("水杉")] = 'x';
    CHECK(decode_seed_words(content).size() == 2);
    CHECK(decode_seed_words(content.substr(0, content.size() - 3)).size() == 1);
}

void the_shelf_answers_with_the_heaviest_of_the_switched_on_sources() {
    SeedShelf shelf;
    shelf.put("a", block({seed("shui'shan", "水杉", 10), seed("shui", "水", 5)}), true);
    shelf.put("b", block({seed("shui'shan", "水杉", 90), seed("shui'shan", "税扇", 20), seed("shu'sheng", "书生", 50)}),
              true);
    CHECK(listed(shelf.at_key(kPinyin, "shui'shan")) == "水杉/90;税扇/20;");
    CHECK(listed(shelf.at_jp(kPinyin, "ss")) == "水杉/90;书生/50;税扇/20;");
    CHECK(listed(shelf.with_prefix(kPinyin, "shu", 2)) == "水杉/90;书生/50;");
    CHECK(shelf.has_prefix(kPinyin, "shu"));
    CHECK(!shelf.has_prefix(kPinyin, "zh"));
    CHECK(shelf.at_key(kLatin, "shui'shan").empty());

    shelf.switch_to("b", false);
    CHECK(listed(shelf.at_key(kPinyin, "shui'shan")) == "水杉/10;");
    CHECK(!shelf.contains(kPinyin, "shui'shan", "税扇"));
    shelf.remove("a");
    CHECK(shelf.at_key(kPinyin, "shui'shan").empty());
    CHECK(!shelf.has_prefix(kPinyin, "shu"));
}

SeedLookups shipped() {
    SeedLookups lookups;
    lookups.readings = [](const std::string &text) {
        std::vector<std::pair<std::string, int64_t>> out;
        const std::pair<const char *, const char *> known[] = {{"水", "shui"},     {"杉", "shan"}, {"塔", "ta"},
                                                               {"你好", "ni'hao"}, {"版", "ban"},  {"猫", "mao"}};
        for (const auto &each : known) {
            if (text == each.first) out.emplace_back(each.second, 100);
        }
        return out;
    };
    lookups.taken = [](msime::DictionaryKind, const std::string &key, const std::string &text) {
        return key == "ni'hao" && text == "你好";
    };
    return lookups;
}

SeedImportResult imported(const std::string &content) {
    SeedImport import(shipped());
    read_seed(content, [&](const ImportRow &row, EntryError error) {
        if (error == EntryError::None) {
            import.add(row);
        } else {
            import.reject(row.line, row.raw, error);
        }
        return true;
    });
    return import.finish();
}

std::string summary(const SeedImportResult &result) {
    std::string out;
    for (const SeedWord &word : result.words) {
        out += std::string(word.kind == kLatin ? "L:" : "") + word.text + "|" + word.key + "|" +
               std::to_string(word.weight) + ";";
    }
    return out;
}

std::string refusals(const SeedImportResult &result) {
    std::string out;
    for (const ImportFailure &failure : result.failures) {
        out += std::to_string(failure.line) + ":" + std::to_string(static_cast<int>(failure.error)) + ";";
    }
    return out;
}

std::string refusal(size_t line, EntryError error) {
    return std::to_string(line) + ":" + std::to_string(static_cast<int>(error)) + ";";
}

void rime_rows_keep_their_readings_and_rank_their_frequencies() {
    const auto result = imported("\xEF\xBB\xBF---\r\nname: demo\r\n...\r\n# comment\r\n\r\n"
                                 "水杉\tshui shan\t100000\r\n水塔\tshui ta\t5\r\n水猫\tshui mao\t100\r\n");
    CHECK(summary(result) == "水杉|shui'shan|1000;水塔|shui'ta|10;水猫|shui'mao|505;");
    CHECK(result.skipped == 0 && result.failed == 0);
}

void libime_rows_split_on_blanks_and_quotes() {
    const auto result = imported("水杉 shui'shan 3\n\"水塔\" \"shui ta\" 3\n水猫 shui'mao\n");
    CHECK(summary(result) == "水杉|shui'shan|10;水塔|shui'ta|10;水猫|shui'mao|10;");
}

void a_missing_or_wrong_reading_is_annotated_for_han_words() {
    const auto result = imported("水杉\n水塔\tshui\t4\n水猫\tzzz\n猫咪\n水3\n");
    CHECK(summary(result) == "水杉|shui'shan|10;水塔|shui'ta|10;水猫|shui'mao|10;");
    CHECK(refusals(result) == refusal(4, EntryError::UnknownHan) + refusal(5, EntryError::NotHanOnly));
    CHECK(result.failed == 2);
}

void words_with_letters_are_filed_as_letter_words() {
    const auto result = imported("Q版\nT塔\tt ta\n3Q猫\n");
    CHECK(summary(result) == "L:Q版|q'ban|10;L:T塔|t'ta|10;");
    CHECK(result.failed == 1);
}

void known_and_repeated_words_are_skipped_and_counted() {
    const auto result = imported("你好\tni hao\n水杉\tshui shan\n水杉\tshui shan\t9\n");
    CHECK(summary(result) == "水杉|shui'shan|10;");
    CHECK(result.skipped == 2);
}

void overlong_words_and_broken_lines_are_reported_and_the_rest_read() {
    std::string longest, over;
    for (size_t i = 0; i < kLongestSeedWord; ++i) longest += "水";
    over = longest + "水";
    const auto result = imported(longest + "\n" + over + "\n水杉\tshui shan\tmany\n\"水塔 shui ta\n" +
                                 "水\x01猫\tshui mao\n水杉\tshui shan");
    CHECK(result.words.size() == 2);
    CHECK(refusals(result) == refusal(2, EntryError::TooLong) + refusal(3, EntryError::WeightNotNumber) +
                                  refusal(4, EntryError::Format) + refusal(5, EntryError::Format));
}

void a_flood_of_bad_lines_is_counted_in_full_and_listed_in_part() {
    std::string content;
    for (size_t i = 0; i < kListedSeedFailures + 7; ++i) content += "a b c d\n";
    const auto result = imported(content);
    CHECK(result.failed == kListedSeedFailures + 7);
    CHECK(result.failures.size() == kListedSeedFailures);
}

struct Home {
    std::shared_ptr<MemoryFiles> files = memory();
    std::shared_ptr<UserData> data = UserData::open("u", files, {});

    void reopen() {
        data.reset();
        data = UserData::open("u", files, {});
        data->words().await_seeds();
    }
    bool add(const std::string &id, const std::vector<SeedWord> &words) {
        return data->write_seed_file(id, encode_seed_words(words)) &&
               data->add_seed_source(id, "name " + id, "rime", block(words), 7);
    }
    std::string at(const std::string &key) const { return listed(data->words().seeds().at_key(kPinyin, key)); }
    bool remove(const std::string &id) {
        return data->delete_seed_source(
            id, [](msime::DictionaryKind, const std::string &, const std::string &text) { return text == "基础词"; });
    }
};

void a_source_is_there_again_after_reopening() {
    Home home;
    CHECK(home.add("s1", {seed("shui'shan", "水杉", 10)}));
    home.reopen();
    CHECK(home.at("shui'shan") == "水杉/10;");
    const auto sources = home.data->seed_sources();
    CHECK(sources.size() == 1 && sources[0].name == "name s1" && sources[0].on && sources[0].format == "rime");
}

void a_replacement_that_cannot_be_logged_leaves_the_old_source_in_place() {
    Home home;
    const std::vector<SeedWord> first{seed("shui'shan", "水杉", 10)}, second{seed("shui'ta", "水塔", 10)};
    CHECK(home.data->write_seed_file("s1", encode_seed_words(first)));
    CHECK(home.data->add_seed_source("s1", "旧版", "pack:trees:1", block(first), 7));
    CHECK(home.data->write_seed_file("s2", encode_seed_words(second)));
    home.files->set_full(true);
    CHECK(!home.data->add_seed_source("s2", "新版", "pack:trees:2", block(second), 8));
    home.files->set_full(false);
    const auto untouched = [&] {
        const auto sources = home.data->seed_sources();
        CHECK(sources.size() == 1 && sources[0].id == "s1" && sources[0].on && sources[0].format == "pack:trees:1");
        CHECK(home.at("shui'shan") == "水杉/10;" && home.at("shui'ta").empty());
    };
    untouched();
    CHECK(home.data->words().commit({EntryRecord{{kPinyin, "ni", "妮"}, kWeightUnit, 0, Origin::Added, 9}}));
    home.reopen();
    untouched();
    CHECK(home.files->has("u/seeds/s1.tsv"));
}

void a_change_to_a_source_that_cannot_be_logged_never_takes_effect() {
    Home home;
    home.add("s1", {seed("shui'shan", "水杉", 10)});
    CHECK(home.data->words().commit({EntryRecord{{kPinyin, "shui'shan", "水杉"}, kWeightUnit, 0, Origin::Learned, 9}}));
    const auto untouched = [&] {
        const auto sources = home.data->seed_sources();
        CHECK(sources.size() == 1 && sources[0].name == "name s1" && sources[0].on);
        CHECK(home.at("shui'shan") == "水杉/10;");
        CHECK(home.data->words().find(kPinyin, "shui'shan", "水杉"));
    };
    home.files->set_full(true);
    CHECK(!home.data->rename_seed_source("s1", "改名"));
    CHECK(!home.data->switch_seed_source("s1", false));
    CHECK(!home.remove("s1"));
    home.files->set_full(false);
    untouched();
    CHECK(home.data->words().commit({EntryRecord{{kPinyin, "ni", "妮"}, kWeightUnit, 0, Origin::Added, 9}}));
    home.reopen();
    untouched();
}

void a_source_switched_off_while_it_was_still_loading_stays_off() {
    Home home;
    home.add("s1", {seed("shui'shan", "水杉", 10)});
    home.data.reset();
    home.data = UserData::open("u", home.files, {});
    CHECK(home.data->switch_seed_source("s1", false));
    home.data->words().await_seeds();
    CHECK(home.at("shui'shan").empty());
}

void a_switched_off_source_is_kept_but_not_offered() {
    Home home;
    home.add("s1", {seed("shui'shan", "水杉", 10)});
    CHECK(home.data->switch_seed_source("s1", false));
    CHECK(home.at("shui'shan").empty());
    home.reopen();
    CHECK(home.at("shui'shan").empty());
    CHECK(home.data->seed_block("s1")->words().size() == 1);
    CHECK(home.data->switch_seed_source("s1", true));
    CHECK(home.at("shui'shan") == "水杉/10;");
    CHECK(!home.data->switch_seed_source("nothing", true));
}

void a_name_is_required_and_bounded() {
    Home home;
    home.add("s1", {seed("shui'shan", "水杉", 10)});
    CHECK(!home.data->rename_seed_source("s1", ""));
    std::string longest;
    for (size_t i = 0; i < UserData::kLongestSourceName; ++i) longest += "名";
    CHECK(!home.data->rename_seed_source("s1", longest + "名"));
    CHECK(home.data->rename_seed_source("s1", longest));
    home.reopen();
    CHECK(home.data->seed_sources().front().name == longest);
}

void deleting_a_source_forgets_only_what_nothing_else_holds() {
    Home home;
    home.add("s1", {seed("a", "独有", 10), seed("a", "两家", 10), seed("a", "基础词", 10), seed("a", "自添", 10),
                    seed("a", "只计次", 10), seed("a", "改过", 10), seed("a", "整句", 10)});
    home.add("s2", {seed("a", "两家", 10)});
    const Context typed{kPinyin, "a"};
    const auto learned = [](const std::string &text) {
        return EntryRecord{{kPinyin, "a", text}, 5 * kWeightUnit, 0, Origin::Learned, 8};
    };
    home.data->words().commit(
        {learned("独有"), learned("两家"), learned("基础词"),
         EntryRecord{{kPinyin, "a", "自添"}, 5 * kWeightUnit, 0, Origin::Added, 8},
         CountRecord{typed, "a", "只计次", 2}, FixRecord{typed, "a", "独有", 1}, CountRecord{typed, "a", "基础词", 3},
         EntryRecord{{kPinyin, "a", "改过"}, 7 * kWeightUnit, 0, Origin::Edited, 8},
         EntryRecord{
             {kPinyin, "a", "整句"}, kWeightUnit, 0, Origin::Temporary, static_cast<int64_t>(std::time(nullptr))}});
    CHECK(home.remove("s1"));
    const msime::UserDictionary &own = home.data->words();
    CHECK(own.find(kPinyin, "a", "独有") == nullptr);
    CHECK(own.fixed_position(typed, "a", "独有") == 0);
    CHECK(own.count(typed, "a", "只计次") == 0);
    CHECK(own.find(kPinyin, "a", "两家") != nullptr);
    CHECK(own.find(kPinyin, "a", "基础词") != nullptr);
    CHECK(own.find(kPinyin, "a", "自添") != nullptr);
    CHECK(own.find(kPinyin, "a", "改过") != nullptr);
    CHECK(own.find(kPinyin, "a", "整句") != nullptr);
    CHECK(own.count(typed, "a", "基础词") == 3);
    CHECK(!own.deleted(kPinyin, "a", "独有"));
    CHECK(home.at("a") == "两家/10;");
    CHECK(!home.files->has("u/seeds/s1.tsv"));
    CHECK(home.data->seed_sources().size() == 1);
    CHECK(!home.data->switch_seed_source("s1", true));
    home.reopen();
    CHECK(home.at("a") == "两家/10;");
}

void an_import_stopped_at_any_step_leaves_no_half_source() {
    const std::vector<SeedWord> words{seed("shui'shan", "水杉", 10), seed("shui'ta", "水塔", 10)};
    bool finished = false;
    for (int step = 0; !finished && step < 20; ++step) {
        for (const int torn : {0, 40, 100}) {
            Home home;
            home.files->reset_mutations();
            home.files->set_crash_at(step);
            home.files->set_torn_percent(torn);
            const bool added = home.add("s1", words);
            finished = !home.files->crashed();
            auto files = copy_of(*home.files);
            home.data.reset();
            const auto reopened = UserData::open("u", files, {});
            reopened->words().await_seeds();
            const auto sources = reopened->seed_sources();
            const size_t held = reopened->words().seeds().with_prefix(kPinyin, "shui", 10).size();
            CHECK(sources.empty() ? held == 0 : held == 2);
            if (added) CHECK(sources.size() == 1);
            if (torn == 0) {
                for (const std::string &name : files->list("u/seeds"))
                    CHECK(!sources.empty() && (name == "s1.tsv" || name == "s1.idx"));
            }
        }
    }
    CHECK(finished);
}

void a_backup_brings_its_sources_to_another_device() {
    Home home;
    home.add("s1", {seed("shui'shan", "水杉", 10)});
    CHECK(home.data->export_snapshot("out/snapshot.tsv"));
    Home other;
    other.files->set("out/snapshot.tsv", home.files->contents().at("out/snapshot.tsv"));
    other.files->set("out/seeds/s1.tsv", home.files->contents().at("out/seeds/s1.tsv"));
    CHECK(other.data->merge_snapshot("out/snapshot.tsv", "out/seeds") >= 0);
    CHECK(other.at("shui'shan") == "水杉/10;");
    CHECK(other.files->has("u/seeds/s1.idx"));
    CHECK(other.data->clear());
    CHECK(other.at("shui'shan").empty());
    CHECK(other.data->seed_sources().empty());
}

struct Gate {
    std::mutex mutex;
    std::condition_variable changed;
    bool open = false;
    bool expired = false;

    void hold(const std::string &path) {
        if (path.find("/seeds/") == std::string::npos || path.find(".tsv") == std::string::npos) return;
        std::unique_lock<std::mutex> lock(mutex);
        if (!changed.wait_for(lock, std::chrono::seconds(5), [this] { return open; })) expired = true;
    }
    void release() {
        const std::lock_guard<std::mutex> lock(mutex);
        open = true;
        changed.notify_all();
    }
};

msime::Candidate candidate_from(msime::Source source, const std::string &key, const std::string &text) {
    msime::Candidate candidate;
    candidate.text = text;
    candidate.key = key;
    candidate.source = msime::CandidateSource(source);
    return candidate;
}

void pick_sentence(UserData &data, const std::string &key, const std::string &text) {
    const msime::Candidate sentence = candidate_from(msime::Source::Sentence, key, text);
    const std::vector<msime::Candidate> shown{sentence};
    msime::pipeline::Learner learner;
    learner.user = &data.words();
    learner.learn(msime::SessionOptions{}, msime::Resources{}, Shown{shown, key, 1000}, 0, false);
}

struct Loading {
    Home home;
    Gate gate;
    std::thread releaser;

    explicit Loading(const std::function<void(UserData &)> &before = {}) {
        home.add("s1", {seed("shui'shan", "水杉", 10)});
        if (before) before(*home.data);
        home.data.reset();
        home.files->set_during_read([this](const std::string &path) { gate.hold(path); });
        home.data = UserData::open("u", home.files, {});
    }
    ~Loading() {
        finish();
        home.data.reset();
        home.files->set_during_read(nullptr);
    }
    void pick_both() {
        pick_sentence(*home.data, "shui'shan", "水杉");
        pick_sentence(*home.data, "shui'dan", "税单");
    }
    void release_shortly() {
        releaser = std::thread([this] {
            std::this_thread::sleep_for(std::chrono::milliseconds(200));
            gate.release();
        });
    }
    void finish() {
        gate.release();
        if (releaser.joinable()) releaser.join();
        if (home.data) home.data->words().await_seeds();
    }
    bool has(const std::string &key, const std::string &text) const {
        const msime::UserWord *word = home.data->words().find(kPinyin, key, text);
        return word && !word->deleted;
    }
};

void a_word_picked_while_the_sources_load_is_written_at_once_and_a_source_word_is_not() {
    Loading loading;
    loading.pick_both();
    CHECK(!loading.gate.expired);
    CHECK(loading.has("shui'dan", "税单"));
    CHECK(!loading.has("shui'shan", "水杉"));
    loading.finish();
    CHECK(loading.has("shui'dan", "税单"));
    CHECK(!loading.has("shui'shan", "水杉"));
    pick_sentence(*loading.home.data, "shu'sheng", "书生");
    CHECK(loading.has("shu'sheng", "书生"));
}

void a_pick_while_loading_leaves_what_was_learned_before() {
    const Context typed{kPinyin, "shuishan"};
    Loading loading([&](UserData &data) {
        data.words().commit({EntryRecord{{kPinyin, "shui'shan", "水杉"}, 3 * kWeightUnit, 0, Origin::Learned, 8},
                             CountRecord{typed, "shui'shan", "水杉", 4}});
    });
    pick_sentence(*loading.home.data, "shui'shan", "水杉");
    loading.finish();
    const msime::UserWord *word = loading.home.data->words().find(kPinyin, "shui'shan", "水杉");
    CHECK(word && word->origin == Origin::Learned && word->weight == 3 * kWeightUnit);
    CHECK(loading.home.data->words().count(typed, "shui'shan", "水杉") == 4);
}

void a_damaged_index_is_not_trusted() {
    Loading loading;
    loading.finish();
    loading.home.data.reset();
    loading.home.files->set_during_read(nullptr);
    const std::string index = loading.home.files->contents().at("u/seeds/s1.idx");
    std::string flipped = index;
    flipped.front() = static_cast<char>(flipped.front() ^ 1);
    for (const std::string &damaged : {std::string(), index.substr(0, index.size() / 2), index.substr(8),
                                       std::string(index.size(), '\0'), flipped}) {
        loading.home.data.reset();
        CHECK(loading.home.files->write("u/seeds/s1.idx", damaged));
        loading.home.data = UserData::open("u", loading.home.files, {});
        pick_sentence(*loading.home.data, "shui'shan", "水杉");
        CHECK(!loading.has("shui'shan", "水杉"));
        CHECK(loading.home.files->contents().at("u/seeds/s1.idx") == index);
    }
}

void a_missing_index_is_written_again() {
    Loading loading;
    loading.finish();
    loading.home.data.reset();
    loading.home.files->set_during_read(nullptr);
    const std::string index = loading.home.files->contents().at("u/seeds/s1.idx");
    CHECK(loading.home.files->remove("u/seeds/s1.idx"));
    loading.home.data = UserData::open("u", loading.home.files, {});
    CHECK(loading.home.files->has("u/seeds/s1.idx") && loading.home.files->contents().at("u/seeds/s1.idx") == index);
    pick_sentence(*loading.home.data, "shui'shan", "水杉");
    CHECK(!loading.has("shui'shan", "水杉"));
    CHECK(loading.home.remove("s1"));
    CHECK(!loading.home.files->has("u/seeds/s1.idx"));
}

void a_word_picked_while_loading_survives_the_process_being_killed() {
    Loading loading;
    loading.pick_both();
    const auto disk = copy_of(*loading.home.files);
    const auto reopened = UserData::open("u", disk, {});
    CHECK(reopened->words().find(kPinyin, "shui'dan", "税单") != nullptr);
}

void a_word_picked_while_loading_survives_the_engine_being_rebuilt() {
    Loading loading;
    loading.pick_both();
    loading.gate.release();
    loading.home.reopen();
    CHECK(loading.has("shui'dan", "税单"));
    CHECK(!loading.has("shui'shan", "水杉"));
}

void switching_a_source_off_while_loading_keeps_the_picks_apart() {
    Loading loading;
    loading.pick_both();
    loading.release_shortly();
    CHECK(loading.home.data->switch_seed_source("s1", false));
    loading.finish();
    CHECK(loading.has("shui'dan", "税单"));
    CHECK(!loading.has("shui'shan", "水杉"));
}

void deleting_a_source_while_loading_keeps_the_users_picks() {
    Loading loading;
    loading.pick_both();
    loading.release_shortly();
    CHECK(loading.home.remove("s1"));
    loading.finish();
    CHECK(loading.has("shui'dan", "税单"));
    CHECK(!loading.has("shui'shan", "水杉"));
}

void clearing_while_loading_brings_nothing_back() {
    Loading loading([](UserData &data) {
        data.words().commit({EntryRecord{{kPinyin, "shui'shan", "水杉"}, kWeightUnit, 0, Origin::Learned, 8}});
    });
    loading.pick_both();
    loading.release_shortly();
    CHECK(loading.home.data->clear());
    loading.finish();
    CHECK(loading.home.data->words().find(kPinyin, "shui'shan", "水杉") == nullptr);
    CHECK(loading.home.data->words().find(kPinyin, "shui'dan", "税单") == nullptr);
}

void a_backup_taken_while_loading_holds_the_users_picks_only() {
    Loading loading;
    loading.pick_both();
    loading.release_shortly();
    CHECK(loading.home.data->export_snapshot("out/snapshot.tsv"));
    const std::string saved = loading.home.files->contents().at("out/snapshot.tsv");
    CHECK(saved.find("税单") != std::string::npos);
    CHECK(saved.find("\t水杉\t") == std::string::npos);
}

void restoring_a_backup_while_loading_loses_no_pick() {
    Home older;
    CHECK(older.data->export_snapshot("out/snapshot.tsv"));
    Loading loading;
    loading.home.files->set("in/snapshot.tsv", older.files->contents().at("out/snapshot.tsv"));
    loading.pick_both();
    loading.release_shortly();
    CHECK(loading.home.data->merge_snapshot("in/snapshot.tsv", "in/seeds") >= 0);
    loading.finish();
    CHECK(loading.has("shui'dan", "税单"));
    CHECK(!loading.has("shui'shan", "水杉"));
}

void a_sentence_is_remembered_only_when_nothing_else_has_it() {
    Home home;
    home.add("s1", {seed("shui'shan", "水杉", 10)});
    pick_sentence(*home.data, "shui'shan", "水杉");
    CHECK(home.data->words().find(kPinyin, "shui'shan", "水杉") == nullptr);
    home.data->words().commit({EntryRecord{{kPinyin, "shui'dan", "税单"}, kWeightUnit, 0, Origin::Learned, 8}});
    pick_sentence(*home.data, "shui'dan", "税单");
    const msime::UserWord *word = home.data->words().find(kPinyin, "shui'dan", "税单");
    CHECK(word && word->origin == Origin::Temporary);
    home.data->words().commit({EntryRecord{{kPinyin, "shu'sheng", "书生"},
                                           kWeightUnit,
                                           0,
                                           Origin::Learned,
                                           8,
                                           msime::SentenceWeight::before_pin(5 * kWeightUnit)}});
    pick_sentence(*home.data, "shu'sheng", "书生");
    const msime::UserWord *pinned = home.data->words().find(kPinyin, "shu'sheng", "书生");
    CHECK(pinned && pinned->sentence.pinned());
}

void a_newer_version_of_a_pack_keeps_what_was_learned_about_its_words() {
    Home home;
    const std::vector<SeedWord> words{seed("a", "独有", 10), seed("a", "将删", 10)};
    CHECK(home.data->write_seed_file("s1", encode_seed_words(words)));
    CHECK(home.data->add_seed_source("s1", "pack", "pack:x:1", block(words), 7));
    const Context typed{kPinyin, "a"};
    home.data->words().commit({EntryRecord{{kPinyin, "a", "独有"}, kWeightUnit, 0, Origin::Learned, 8},
                               CountRecord{typed, "a", "将删", 2}, FixRecord{typed, "a", "独有", 1}});
    CHECK(home.data->write_seed_file("s2", encode_seed_words({words[0]})));
    CHECK(home.data->add_seed_source("s2", "pack", "pack:x:2", block({words[0]}), 8));
    const msime::UserDictionary &own = home.data->words();
    CHECK(home.data->seed_sources().size() == 1);
    CHECK(own.find(kPinyin, "a", "独有") != nullptr);
    CHECK(own.fixed_position(typed, "a", "独有") == 1);
    CHECK(own.count(typed, "a", "将删") == 2);
}

void switched_off_sources_leave_memory_when_no_one_is_looking() {
    Home home;
    home.add("s1", {seed("shui'shan", "水杉", 10)});
    home.add("s2", {seed("shui'ta", "水塔", 10)});
    CHECK(home.data->switch_seed_source("s1", false));
    home.data->release_switched_off();
    CHECK(!home.data->words().seeds().block("s1"));
    CHECK(home.data->words().seeds().block("s2") != nullptr);
    home.data->load_seed_blocks();
    home.data->words().await_seeds();
    CHECK(home.data->words().seeds().block("s1") != nullptr);
    home.data->release_switched_off();
    home.data->load_seed_blocks();
    home.data->release_switched_off();
    home.data->words().await_seeds();
    CHECK(!home.data->words().seeds().block("s1"));
    CHECK(home.data->switch_seed_source("s1", true));
    CHECK(home.at("shui'shan") == "水杉/10;");
}

constexpr int kSequences = 200;
constexpr int kSteps = 24;

struct Keyed {
    const char *key;
    const char *input;
    std::vector<const char *> texts;
};

const std::vector<Keyed> kKeyed = {{"shui'shan", "shuishan", {"水杉", "税扇", "睡山"}},
                                   {"shui'dan", "shuidan", {"税单", "水弹"}},
                                   {"shu'sheng", "shusheng", {"书生", "书声"}}};

std::vector<msime::Candidate> offered_for(const Keyed &keyed, msime::Source source) {
    std::vector<msime::Candidate> out;
    for (size_t i = 0; i < keyed.texts.size(); ++i) {
        msime::Candidate candidate = candidate_from(source, keyed.key, keyed.texts[i]);
        candidate.consumed_raw = static_cast<int>(std::string(keyed.input).size());
        candidate.weight = static_cast<int32_t>(100 - 30 * i);
        out.push_back(candidate);
    }
    return out;
}

void play(UserData &data, unsigned number) {
    std::mt19937 random(number);
    msime::pipeline::Learner learner;
    learner.user = &data.words();
    msime::UserDictionary &user = data.words();
    const auto permit = msime::LearningPermit::when(true);
    for (int step = 0; step < kSteps; ++step) {
        const Keyed &keyed = kKeyed[random() % kKeyed.size()];
        const size_t at = random() % keyed.texts.size();
        const int op = static_cast<int>(random() % 9);
        const auto words = offered_for(keyed, msime::Source::Quanpin);
        auto sentence = offered_for(keyed, msime::Source::Sentence);
        sentence = {sentence[at]};
        const Shown listed{words, keyed.input, 1000 + step};
        const Shown whole{sentence, keyed.input, 1000 + step};
        const auto learn = [&](const Shown &shown, size_t index) {
            learner.learn(msime::SessionOptions{}, msime::Resources{}, shown, index, false);
        };
        const std::string text = keyed.texts[at];
        if (op == 0) {
            learn(whole, 0);
        } else if (op == 1) {
            learn(listed, at);
        } else if (op == 2) {
            learn(listed, at);
            learn(listed, at);
        } else if (op == 3) {
            pin_listed(user, listed, text);
        } else if (op == 4) {
            fix_listed(user, listed, text, 1);
        } else if (op == 5) {
            fix_listed(user, listed, text, 0);
        } else if (op == 6) {
            delete_listed(user, listed, text);
        } else if (op == 7) {
            add_word(user, keyed.key, text, 1000 + step);
        } else {
            keep_composed_word(*permit, user, keyed.key, text, 1000 + step);
        }
    }
}

std::string kept_in(UserData &data, MemoryFiles &files) {
    if (!data.export_snapshot("out/compare.tsv")) return "export failed";
    const std::string all = files.contents().at("out/compare.tsv");
    return all.substr(all.find('\n') + 1);
}

std::pair<std::string, std::string> played(unsigned number, bool while_loading) {
    Home home;
    home.add("s1", {seed("shui'shan", "水杉", 10), seed("shu'sheng", "书生", 10)});
    home.data.reset();
    Gate gate;
    gate.open = !while_loading;
    home.files->set_during_read([&](const std::string &path) { gate.hold(path); });
    home.data = UserData::open("u", home.files, {});
    if (!while_loading) home.data->words().await_seeds();
    play(*home.data, number);
    CHECK(!gate.expired);
    gate.release();
    home.data->words().await_seeds();
    const std::string live = kept_in(*home.data, *home.files);
    home.reopen();
    const std::string reopened = kept_in(*home.data, *home.files);
    home.data.reset();
    home.files->set_during_read(nullptr);
    return {live, reopened};
}

void what_is_done_while_the_sources_load_leaves_the_same_user_data() {
    int differing = 0;
    for (unsigned number = 1; number <= kSequences; ++number) {
        const auto after = played(number, false);
        const auto during = played(number, true);
        if (after == during) continue;
        if (++differing == 1) {
            std::printf("sequence %u\nafter:\n%s\nduring:\n%s\n", number, after.first.c_str(), during.first.c_str());
        }
    }
    std::printf("%d of %d sequences differ\n", differing, kSequences);
    CHECK(differing == 0);
}

} // namespace

int main() {
    words_survive_their_file_and_a_damaged_line_costs_only_itself();
    the_shelf_answers_with_the_heaviest_of_the_switched_on_sources();
    rime_rows_keep_their_readings_and_rank_their_frequencies();
    libime_rows_split_on_blanks_and_quotes();
    a_missing_or_wrong_reading_is_annotated_for_han_words();
    words_with_letters_are_filed_as_letter_words();
    known_and_repeated_words_are_skipped_and_counted();
    overlong_words_and_broken_lines_are_reported_and_the_rest_read();
    a_flood_of_bad_lines_is_counted_in_full_and_listed_in_part();
    a_source_is_there_again_after_reopening();
    a_replacement_that_cannot_be_logged_leaves_the_old_source_in_place();
    a_change_to_a_source_that_cannot_be_logged_never_takes_effect();
    a_source_switched_off_while_it_was_still_loading_stays_off();
    a_switched_off_source_is_kept_but_not_offered();
    a_name_is_required_and_bounded();
    deleting_a_source_forgets_only_what_nothing_else_holds();
    an_import_stopped_at_any_step_leaves_no_half_source();
    a_backup_brings_its_sources_to_another_device();
    a_word_picked_while_the_sources_load_is_written_at_once_and_a_source_word_is_not();
    a_pick_while_loading_leaves_what_was_learned_before();
    a_damaged_index_is_not_trusted();
    a_missing_index_is_written_again();
    a_word_picked_while_loading_survives_the_process_being_killed();
    a_word_picked_while_loading_survives_the_engine_being_rebuilt();
    switching_a_source_off_while_loading_keeps_the_picks_apart();
    deleting_a_source_while_loading_keeps_the_users_picks();
    clearing_while_loading_brings_nothing_back();
    a_backup_taken_while_loading_holds_the_users_picks_only();
    restoring_a_backup_while_loading_loses_no_pick();
    a_sentence_is_remembered_only_when_nothing_else_has_it();
    a_newer_version_of_a_pack_keeps_what_was_learned_about_its_words();
    switched_off_sources_leave_memory_when_no_one_is_looking();
    what_is_done_while_the_sources_load_leaves_the_same_user_data();
    return report();
}
