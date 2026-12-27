#include "msd_writer.h"
#include "msime/capi/dictionary.h"
#include "msime/capi/seeds.h"
#include "msime/learning/user_data.h"
#include "msime/utf8.h"
#include "support.h"

#include <algorithm>
#include <chrono>
#include <ctime>
#include <filesystem>
#include <memory>
#include <string>
#include <thread>
#include <vector>

namespace {

std::string first_line(const std::string &reply) {
    return reply.substr(0, reply.find('\n'));
}

std::string import_as(MsimeSession *s, const std::string &name, const std::string &content) {
    MsimeSeedImport *job = msime_seed_import_begin(s);
    const std::string reply = msime_seed_import_text(job, content.c_str());
    msime_seed_import_commit(job, name.c_str(), "rime");
    msime_seed_import_free(job);
    return first_line(reply);
}

std::string newest_source(MsimeSession *s) {
    std::string sources = msime_seed_sources(s);
    if (sources.empty()) return {};
    const size_t line = sources.rfind('\n');
    if (line != std::string::npos) sources = sources.substr(line + 1);
    return sources.substr(0, sources.find('\t'));
}

void retype(MsimeSession *s, const std::string &letters) {
    msime_clear(s);
    type_letters(s, letters);
}

int place(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

void imported_words_follow_the_shipped_ones_in_every_way_of_typing(int argc, char **argv) {
    Fixture f(argc, argv, "seed_candidates");
    retype(f.s, "shuishanta");
    CHECK(!has_candidate(f.s, "水杉塔"));
    CHECK(import_as(f.s, "demo", "水杉塔\n泥嚎\tni hao\n你好\tni hao\n坏\tzz zz\nQ版猫\n水杉塔水杉\n") == "0\t4\t2\t0");

    retype(f.s, "shuishanta");
    CHECK(place(f.s, "水杉塔") == 0);
    retype(f.s, "sst");
    CHECK(has_candidate(f.s, "水杉塔"));
    retype(f.s, "sstss");
    CHECK(has_candidate(f.s, "水杉塔水杉"));
    retype(f.s, "nihao");
    CHECK(place(f.s, "你好") == 0);
    CHECK(place(f.s, "泥嚎") > 0);
    retype(f.s, "qbanmao");
    CHECK(has_candidate(f.s, "Q版猫"));
}

std::vector<std::string> listed(MsimeSession *s) {
    std::vector<std::string> out;
    for (int i = 0; i < msime_candidate_count(s); ++i) out.emplace_back(msime_candidate_text(s, i));
    return out;
}

void jianpin_keeps_at_most_four_places_for_seed_words(int argc, char **argv) {
    Fixture f(argc, argv, "seed_seats");
    const std::vector<std::string> seeds{"水珊", "书珊", "诗珊", "松珊", "说珊", "扫珊"};
    retype(f.s, "ss");
    const std::vector<std::string> before = listed(f.s);
    CHECK(before.size() >= 16);
    import_as(f.s, "demo",
              "水珊\tshui shan\t60\n书珊\tshu shan\t50\n诗珊\tshi shan\t40\n"
              "松珊\tsong shan\t30\n说珊\tshuo shan\t20\n扫珊\tsao shan\t10\n");
    retype(f.s, "ss");
    for (size_t i = 0; i < seeds.size(); ++i) CHECK(has_candidate(f.s, seeds[i]) == (i < 4));

    std::vector<std::string> shipped_after = listed(f.s);
    for (const auto &seed : seeds) {
        shipped_after.erase(std::remove(shipped_after.begin(), shipped_after.end(), seed), shipped_after.end());
    }
    auto next = before.begin();
    for (const auto &text : shipped_after) {
        next = std::find(next, before.end(), text);
        CHECK(next != before.end());
        if (next == before.end()) break;
    }

    CHECK(msime_seed_switch(f.s, newest_source(f.s).c_str(), 0) == 1);
    retype(f.s, "ss");
    CHECK(listed(f.s) == before);
}

void letter_words_are_found_by_any_prefix_in_either_pinyin_scheme(int argc, char **argv) {
    Fixture f(argc, argv, "seed_letters");
    import_as(f.s, "demo", "Q版猫\n猫Q版\n");
    for (const char *typed : {"qbanmao", "qbanm", "maoqban"}) {
        retype(f.s, typed);
        CHECK(has_candidate(f.s, typed[0] == 'q' ? "Q版猫" : "猫Q版"));
    }
    retype(f.s, "qbanx");
    CHECK(!has_candidate(f.s, "Q版猫"));
    msime_set_scheme(f.s, 1);
    retype(f.s, "qbjmc");
    CHECK(has_candidate(f.s, "Q版猫"));
}

void after_a_restart_the_words_arrive_while_typing(int argc, char **argv) {
    Fixture f(argc, argv, "seed_restart");
    import_as(f.s, "demo", "水杉塔\n");
    msime_destroy(f.s);
    f.s = msime_create();
    CHECK(msime_init(f.s, (f.dict_dir + "/pinyin.msd").c_str(), (f.dict_dir + "/english.msd").c_str(),
                     f.user_data.c_str()) == 1);
    msime_set_scheme(f.s, 0);
    bool arrived = false;
    for (int attempt = 0; !arrived && attempt < 500; ++attempt) {
        retype(f.s, "shuishanta");
        arrived = has_candidate(f.s, "水杉塔");
        if (!arrived) std::this_thread::sleep_for(std::chrono::milliseconds(10));
    }
    CHECK(arrived);
}

void switching_a_source_off_takes_its_words_away_at_once(int argc, char **argv) {
    Fixture f(argc, argv, "seed_switch");
    import_as(f.s, "demo", "水杉塔\nQ版猫\n");
    const std::string source = newest_source(f.s);
    type_letters(f.s, "shuishanta");
    CHECK(has_candidate(f.s, "水杉塔"));
    CHECK(msime_seed_switch(f.s, source.c_str(), 0) == 1);
    CHECK(!has_candidate(f.s, "水杉塔"));
    retype(f.s, "qbanmao");
    CHECK(!has_candidate(f.s, "Q版猫"));
    CHECK(msime_seed_switch(f.s, source.c_str(), 1) == 1);
    CHECK(has_candidate(f.s, "Q版猫"));
}

void a_picked_word_stays_only_as_long_as_its_source(int argc, char **argv) {
    Fixture f(argc, argv, "seed_delete");
    msime_set_option_by_key(f.s, "frequency_adjustment.mode", 1);
    import_as(f.s, "demo", "泥嚎\tni hao\n");
    const std::string source = newest_source(f.s);
    type_letters(f.s, "nihao");
    const int before = place(f.s, "泥嚎");
    msime_select(f.s, before);
    retype(f.s, "nihao");
    CHECK(place(f.s, "泥嚎") >= 0 && place(f.s, "泥嚎") < before);
    CHECK(std::string(msime_dictionary_export(f.s, 0)).empty());

    CHECK(msime_seed_switch(f.s, source.c_str(), 0) == 1);
    CHECK(!has_candidate(f.s, "泥嚎"));
    CHECK(msime_seed_switch(f.s, source.c_str(), 1) == 1);
    CHECK(msime_seed_delete(f.s, source.c_str()) == 1);
    CHECK(!has_candidate(f.s, "泥嚎"));
    CHECK(std::string(msime_seed_sources(f.s)).empty());
    import_as(f.s, "again", "泥嚎\tni hao\n");
    retype(f.s, "nihao");
    CHECK(place(f.s, "泥嚎") == before);
}

void a_source_lists_edits_and_loses_single_words(int argc, char **argv) {
    Fixture f(argc, argv, "seed_browse");
    import_as(f.s, "demo", "水杉塔\n泥嚎\tni hao\nQ版猫\n");
    const std::string source = newest_source(f.s);
    CHECK(std::string(msime_seed_browse(f.s, source.c_str(), 0, 10)) ==
          "3\n0\tni'hao\t泥嚎\t10\n0\tshui'shan'ta\t水杉塔\t10\n5\tq'ban'mao\tQ版猫\t10");
    CHECK(std::string(msime_seed_browse(f.s, source.c_str(), 1, 1)) == "3\n0\tshui'shan'ta\t水杉塔\t10");

    CHECK(first_line(msime_seed_save(f.s, source.c_str(), "q'ban'mao", "Q版猫", "Q版狗", "", -1)) != "0\t0\t0");
    CHECK(first_line(msime_seed_save(f.s, source.c_str(), "ni'hao", "泥嚎", "拟嚎", "ni hao", 20)) == "0\t0\t0");
    CHECK(std::string(msime_seed_browse(f.s, source.c_str(), 0, 10)) ==
          "2\n0\tshui'shan'ta\t水杉塔\t10\n5\tq'ban'mao\tQ版猫\t10");
    CHECK(std::string(msime_dictionary_export(f.s, 0)) == "拟嚎\tni'hao\t20\n");

    CHECK(msime_dictionary_delete(f.s, 0, "shui'shan'ta", "水杉塔") == 0);
    CHECK(std::string(msime_seed_browse(f.s, source.c_str(), 0, 10)) == "1\n5\tq'ban'mao\tQ版猫\t10");
    CHECK(import_as(f.s, "more", "水杉塔\n") == "1\t0\t1\t0");
    CHECK(msime_seed_delete(f.s, source.c_str()) == 1);
    retype(f.s, "nihao");
    CHECK(has_candidate(f.s, "拟嚎"));
}

void a_file_with_nothing_new_makes_no_source(int argc, char **argv) {
    Fixture f(argc, argv, "seed_nothing");
    CHECK(import_as(f.s, "a", "你好\tni hao\n") == "1\t0\t1\t0");
    CHECK(import_as(f.s, "b", "") == "1\t0\t0\t0");
    CHECK(std::string(msime_seed_sources(f.s)).empty());
}

void a_cancelled_import_leaves_nothing_and_progress_reaches_the_end(int argc, char **argv) {
    Fixture f(argc, argv, "seed_cancel");
    std::string content;
    for (int i = 0; i < 200000; ++i) content += "水杉塔\tshui shan ta\n";

    MsimeSeedImport *cancelled = msime_seed_import_begin(f.s);
    msime_seed_import_cancel(cancelled);
    CHECK(first_line(msime_seed_import_text(cancelled, content.c_str())) == "2\t0\t0\t0");
    CHECK(msime_seed_import_commit(cancelled, "a", "rime") == 0);
    msime_seed_import_free(cancelled);
    CHECK(std::string(msime_seed_sources(f.s)).empty());

    MsimeSeedImport *job = msime_seed_import_begin(f.s);
    CHECK(msime_seed_import_progress(job) == 0);
    std::string reply;
    std::thread reader([&] { reply = msime_seed_import_text(job, content.c_str()); });
    type_letters(f.s, "nihao");
    CHECK(place(f.s, "你好") == 0);
    reader.join();
    CHECK(msime_seed_import_progress(job) == 1000);
    CHECK(first_line(reply) == "0\t1\t199999\t0");
    CHECK(std::string(msime_seed_sources(f.s)).empty());
    msime_seed_import_free(job);
    CHECK(std::string(msime_seed_sources(f.s)).empty());
}

void a_professional_pack_becomes_a_source(int argc, char **argv) {
    Fixture f(argc, argv, "seed_pack");
    const std::string pack = "seed_pack_fixture.msd";
    CHECK(msd_writer::write(pack, {{"shui'shan'ta", "水杉塔", 10, "sst"}, {"ni'hao", "你好", 10, "nh"}}));
    MsimeSeedImport *job = msime_seed_import_begin(f.s);
    CHECK(first_line(msime_seed_import_pack(job, pack.c_str())) == "0\t1\t1\t0");
    CHECK(msime_seed_import_commit(job, "示例词库", "pack:pack-works:g1") == 1);
    msime_seed_import_free(job);
    type_letters(f.s, "shuishanta");
    CHECK(has_candidate(f.s, "水杉塔"));
    CHECK(std::string(msime_seed_sources(f.s)).find("\t1\t1\tpack:pack-works:g1\t示例词库") != std::string::npos);

    MsimeSeedImport *broken = msime_seed_import_begin(f.s);
    CHECK(first_line(msime_seed_import_pack(broken, "no_such_pack.msd")) == "4\t0\t0\t0");
    msime_seed_import_free(broken);
    std::remove(pack.c_str());
}

void a_nine_key_keyboard_offers_them_without_putting_them_first(int argc, char **argv) {
    Fixture f(argc, argv, "seed_nine");
    msime_set_scheme(f.s, 2);
    import_as(f.s, "demo", "泥嚎\tni hao\n");
    type_digits(f.s, "64426");
    CHECK(place(f.s, "泥嚎") != 0);
    CHECK(has_candidate(f.s, "泥嚎"));
}

std::shared_ptr<msime::learning::UserData> data_of(const Fixture &f) {
    return msime::learning::UserData::open(f.user_data, {});
}

msime::learning::EntryRecord record(const std::string &text, msime::learning::Origin origin, int64_t weight) {
    return {{msime::DictionaryKind::Pinyin, "ni'hao", text},
            weight * msime::learning::kWeightUnit,
            0,
            origin,
            static_cast<int64_t>(std::time(nullptr))};
}

int64_t weight_of(const Fixture &f, const std::string &text) {
    const auto data = data_of(f);
    const auto *word = data->words().find(msime::DictionaryKind::Pinyin, "ni'hao", text);
    return word ? word->weight / msime::learning::kWeightUnit : -1;
}

void words_of_the_users_own_keep_their_weight_through_a_source(int argc, char **argv) {
    using msime::learning::Origin;
    Fixture f(argc, argv, "seed_own");
    data_of(f)->words().commit({record("泥嚎", Origin::Temporary, 1000), record("拟嚎", Origin::Learned, 700)});
    CHECK(import_as(f.s, "demo", "泥嚎\tni hao\n拟嚎\tni hao\n逆嚎\tni hao\n") == "0\t1\t2\t0");
    const std::string source = newest_source(f.s);
    CHECK(std::string(msime_seed_browse(f.s, source.c_str(), 0, 10)) == "1\n0\tni'hao\t逆嚎\t10");
    CHECK(msime_seed_switch(f.s, source.c_str(), 0) == 1);
    CHECK(msime_seed_delete(f.s, source.c_str()) == 1);
    CHECK(weight_of(f, "泥嚎") == 1000);
    CHECK(weight_of(f, "拟嚎") == 700);
}

void a_seed_word_the_user_comes_to_own_is_listed_with_the_users_words(int argc, char **argv) {
    using msime::learning::Origin;
    Fixture f(argc, argv, "seed_taken_over");
    import_as(f.s, "demo", "泥嚎\tni hao\n拟嚎\tni hao\n逆嚎\tni hao\n");
    const std::string source = newest_source(f.s);
    data_of(f)->words().commit({record("泥嚎", Origin::Temporary, 1000)});
    CHECK(std::string(msime_seed_browse(f.s, source.c_str(), 0, 1)).substr(0, 1) == "2");
    const std::string second = msime_seed_browse(f.s, source.c_str(), 1, 5);
    CHECK(second.find("泥嚎") == std::string::npos);
    CHECK(std::count(second.begin(), second.end(), '\n') == 1);
    retype(f.s, "nihao");
    CHECK(place(f.s, "泥嚎") >= 0 && place(f.s, "泥嚎") < place(f.s, "逆嚎"));
    CHECK(msime_seed_delete(f.s, source.c_str()) == 1);
    CHECK(weight_of(f, "泥嚎") == 1000);
}

void a_word_spelled_out_while_its_source_is_off_is_remembered(int argc, char **argv) {
    Fixture f(argc, argv, "seed_spelled");
    msime_set_option_by_key(f.s, "frequency_adjustment.mode", 1);
    import_as(f.s, "demo", "泥嚎\tni hao\n");
    const std::string source = newest_source(f.s);
    retype(f.s, "nihao");
    msime_select(f.s, place(f.s, "泥嚎"));
    CHECK(msime_seed_switch(f.s, source.c_str(), 0) == 1);
    retype(f.s, "nihao");
    CHECK(!has_candidate(f.s, "泥嚎"));
    msime_select(f.s, place(f.s, "泥"));
    msime_select(f.s, place(f.s, "嚎"));
    retype(f.s, "nihao");
    CHECK(has_candidate(f.s, "泥嚎"));
    CHECK(msime_seed_delete(f.s, source.c_str()) == 1);
    retype(f.s, "nihao");
    CHECK(has_candidate(f.s, "泥嚎"));
}

void a_seed_word_spelled_out_is_not_taken_for_the_users_own(int argc, char **argv) {
    Fixture f(argc, argv, "seed_spelled_on");
    import_as(f.s, "demo", "泥嚎\tni hao\n");
    const std::string source = newest_source(f.s);
    retype(f.s, "nihao");
    msime_select(f.s, place(f.s, "泥"));
    msime_select(f.s, place(f.s, "嚎"));
    CHECK(msime_seed_delete(f.s, source.c_str()) == 1);
    retype(f.s, "nihao");
    CHECK(!has_candidate(f.s, "泥嚎"));
}

std::string import_pack_as(const Fixture &f, const std::string &format, const std::string &word) {
    const std::string pack = "seed_pack_record.msd";
    CHECK(msd_writer::write(pack, {{"shui'shan'ta", word, 10, "sst"}}));
    MsimeSeedImport *job = msime_seed_import_begin(f.s);
    const std::string reply = first_line(msime_seed_import_pack(job, pack.c_str()));
    msime_seed_import_commit(job, "pack", format.c_str());
    msime_seed_import_free(job);
    std::remove(pack.c_str());
    return reply;
}

void a_pack_is_imported_once_until_the_user_data_forgets_it(int argc, char **argv) {
    Fixture f(argc, argv, "seed_pack_record");
    CHECK(msime_seed_pack_due(f.s, "pack:works:v1") == 1);
    import_pack_as(f, "pack:works:v1", "水杉塔");
    CHECK(msime_seed_pack_due(f.s, "pack:works:v1") == 0);
    CHECK(msime_seed_pack_due(f.s, "pack:names:v1") == 1);
    CHECK(msime_seed_pack_due(f.s, "pack:works:v2") == 1);

    CHECK(msime_seed_switch(f.s, newest_source(f.s).c_str(), 0) == 1);
    import_pack_as(f, "pack:works:v2", "水杉他");
    const std::string sources = msime_seed_sources(f.s);
    CHECK(std::count(sources.begin(), sources.end(), '\n') == 0);
    CHECK(sources.find("\t0\t1\tpack:works:v2\t") != std::string::npos);
    CHECK(msime_seed_pack_due(f.s, "pack:works:v2") == 0);

    CHECK(msime_seed_forget_pack(f.s, "works") == 1);
    CHECK(msime_seed_pack_due(f.s, "pack:works:v2") == 1);
    import_pack_as(f, "pack:works:v2", "水杉他");
    CHECK(msime_seed_delete(f.s, newest_source(f.s).c_str()) == 1);
    CHECK(msime_seed_pack_due(f.s, "pack:works:v2") == 0);
    CHECK(msime_seed_pack_due(f.s, "pack:works:v3") == 0);
    CHECK(msime_seed_forget_pack(f.s, "works") == 0);
    CHECK(msime_seed_pack_due(f.s, "pack:works:v3") == 0);

    CHECK(data_of(f)->clear());
    CHECK(msime_seed_pack_due(f.s, "pack:works:v3") == 1);
}

void a_source_whose_file_is_gone_is_not_recorded_and_does_not_stop_a_backup(int argc, char **argv) {
    Fixture f(argc, argv, "seed_fileless");
    const std::filesystem::path seeds = std::filesystem::path(f.user_data) / "seeds";
    MsimeSeedImport *job = msime_seed_import_begin(f.s);
    msime_seed_import_text(job, "水杉塔\n");
    std::filesystem::remove_all(seeds);
    CHECK(msime_seed_import_commit(job, "a", "rime") == 0);
    msime_seed_import_free(job);
    CHECK(std::string(msime_seed_sources(f.s)).empty());

    import_as(f.s, "b", "水杉塔\n");
    std::filesystem::remove_all(seeds);
    const std::string backup = f.user_data + "/backup";
    std::filesystem::create_directories(backup);
    CHECK(data_of(f)->export_snapshot(backup + "/snapshot.tsv"));
    Fixture other(argc, argv, "seed_fileless_other");
    CHECK(data_of(other)->merge_snapshot(backup + "/snapshot.tsv", backup + "/seeds") >= 0);
    CHECK(std::string(msime_seed_sources(other.s)).empty());
}

void overlong_input_is_bounded(int argc, char **argv) {
    Fixture f(argc, argv, "seed_bounds");
    MsimeSeedImport *job = msime_seed_import_begin(f.s);
    std::string line;
    for (int i = 0; i < 100; ++i) line += "𠀀";
    const std::string reply = msime_seed_import_text(job, (line + "\n").c_str());
    msime_seed_import_free(job);
    CHECK(reply.substr(reply.rfind('\t') + 1) == line.substr(0, 80 * 4));
    const std::string listed = msime_dictionary_import(f.s, 0, (line + "\n").c_str(), 0);
    CHECK(listed.substr(listed.rfind('\t') + 1) == line.substr(0, 80 * 4));

    import_as(f.s, "demo", "泥嚎\tni hao\n");
    const std::string source = newest_source(f.s);
    CHECK(first_line(msime_seed_save(f.s, source.c_str(), "ni'hao", "泥嚎", "泥嚎", "ni hao", 9000000000000000000LL)) !=
          "0\t0\t0");
}

void all_sources_together_hold_half_a_million_words(int argc, char **argv) {
    Fixture f(argc, argv, "seed_cap");
    const auto lines = [](int from, int count) {
        std::string content;
        for (int i = from; i < from + count; ++i) {
            std::u32string word;
            for (int digit = 0, rest = i; digit < 3; ++digit, rest /= 100) {
                word.push_back(static_cast<char32_t>(0x4e00 + rest % 100 + 100 * digit));
            }
            content += msime::utf32_to_utf8(word) + "\tshui shan ta\n";
        }
        return content;
    };
    CHECK(import_as(f.s, "a", lines(0, 300000)).substr(0, 2) == "0\t");
    MsimeSeedImport *job = msime_seed_import_begin(f.s);
    CHECK(first_line(msime_seed_import_text(job, lines(300000, 250000).c_str())).substr(0, 2) == "5\t");
    CHECK(msime_seed_import_commit(job, "b", "rime") == 0);
    msime_seed_import_free(job);
}

void a_switched_off_source_is_counted_once_it_has_been_read(int argc, char **argv) {
    Fixture f(argc, argv, "seed_off_restart");
    import_as(f.s, "demo", "水杉塔\n");
    CHECK(msime_seed_switch(f.s, newest_source(f.s).c_str(), 0) == 1);
    msime_destroy(f.s);
    f.s = msime_create();
    CHECK(msime_init(f.s, (f.dict_dir + "/pinyin.msd").c_str(), (f.dict_dir + "/english.msd").c_str(),
                     f.user_data.c_str()) == 1);
    std::string sources = msime_seed_sources(f.s);
    CHECK(sources.find("\t0\t-1\t") != std::string::npos);
    for (int attempt = 0; attempt < 500 && sources.find("\t0\t1\t") == std::string::npos; ++attempt) {
        std::this_thread::sleep_for(std::chrono::milliseconds(10));
        sources = msime_seed_sources(f.s);
    }
    CHECK(sources.find("\t0\t1\t") != std::string::npos);
    msime_set_scheme(f.s, 0);
    retype(f.s, "shuishanta");
    CHECK(!has_candidate(f.s, "水杉塔"));
}

void the_list_names_every_source_without_waiting_for_its_words(int argc, char **argv) {
    CHECK(std::string(msime_seed_list(nullptr)).empty());
    Fixture f(argc, argv, "seed_list");
    CHECK(std::string(msime_seed_list(f.s)).empty());
    import_as(f.s, "甲", "水杉塔\n");
    const std::string off = newest_source(f.s);
    MsimeSeedImport *job = msime_seed_import_begin(f.s);
    msime_seed_import_text(job, "泥嚎\tni hao\nQ版猫\n");
    CHECK(msime_seed_import_commit(job, "乙", "pack:community-abc:3") == 1);
    msime_seed_import_free(job);
    const std::string on = newest_source(f.s);
    CHECK(msime_seed_switch(f.s, off.c_str(), 0) == 1);
    msime_destroy(f.s);
    f.s = msime_create();
    CHECK(msime_init(f.s, (f.dict_dir + "/pinyin.msd").c_str(), (f.dict_dir + "/english.msd").c_str(),
                     f.user_data.c_str()) == 1);

    const std::string unread = off + "\t0\t-1\trime\t甲\n" + on + "\t1\t-1\tpack:community-abc:3\t乙";
    CHECK(std::string(msime_seed_list(f.s)) == unread);

    const std::string counted = off + "\t0\t1\trime\t甲\n" + on + "\t1\t2\tpack:community-abc:3\t乙";
    std::string sources = msime_seed_sources(f.s);
    for (int attempt = 0; attempt < 500 && sources != counted; ++attempt) {
        std::this_thread::sleep_for(std::chrono::milliseconds(10));
        sources = msime_seed_sources(f.s);
    }
    CHECK(sources == counted);
    CHECK(std::string(msime_seed_list(f.s)) == counted);
}

} // namespace

int main(int argc, char **argv) {
    imported_words_follow_the_shipped_ones_in_every_way_of_typing(argc, argv);
    after_a_restart_the_words_arrive_while_typing(argc, argv);
    switching_a_source_off_takes_its_words_away_at_once(argc, argv);
    jianpin_keeps_at_most_four_places_for_seed_words(argc, argv);
    letter_words_are_found_by_any_prefix_in_either_pinyin_scheme(argc, argv);
    a_picked_word_stays_only_as_long_as_its_source(argc, argv);
    a_source_lists_edits_and_loses_single_words(argc, argv);
    a_file_with_nothing_new_makes_no_source(argc, argv);
    a_cancelled_import_leaves_nothing_and_progress_reaches_the_end(argc, argv);
    a_professional_pack_becomes_a_source(argc, argv);
    a_nine_key_keyboard_offers_them_without_putting_them_first(argc, argv);
    words_of_the_users_own_keep_their_weight_through_a_source(argc, argv);
    a_seed_word_the_user_comes_to_own_is_listed_with_the_users_words(argc, argv);
    a_seed_word_spelled_out_is_not_taken_for_the_users_own(argc, argv);
    a_word_spelled_out_while_its_source_is_off_is_remembered(argc, argv);
    a_pack_is_imported_once_until_the_user_data_forgets_it(argc, argv);
    a_source_whose_file_is_gone_is_not_recorded_and_does_not_stop_a_backup(argc, argv);
    overlong_input_is_bounded(argc, argv);
    all_sources_together_hold_half_a_million_words(argc, argv);
    a_switched_off_source_is_counted_once_it_has_been_read(argc, argv);
    the_list_names_every_source_without_waiting_for_its_words(argc, argv);
    return report();
}
