#include "msime/learning/user_dictionary.h"
#include "msime/resources/dictionary.h"
#include "support.h"

#include <filesystem>
#include <initializer_list>

namespace {

std::string head(MsimeSession *s, const std::string &input, int count) {
    msime_clear(s);
    type_letters(s, input);
    return join_candidates(s, count);
}

std::string joined(std::initializer_list<const char *> words) {
    std::string out;
    for (const char *word : words) {
        if (!out.empty()) out += " | ";
        out += word;
    }
    return out;
}

void use_fresh_data(MsimeSession *s, const std::string &directory) {
    std::filesystem::remove_all(directory);
    CHECK(msime_set_user_data(s, directory.c_str()) == 1);
}

int index_of(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

void choose(MsimeSession *s, const std::string &input, const std::string &text) {
    msime_clear(s);
    type_letters(s, input);
    const int index = index_of(s, text);
    CHECK(index >= 0);
    CHECK(std::string(msime_select(s, index)) == text);
    msime_clear(s);
}

void act(MsimeSession *s, const std::string &input, const std::string &text, int (*op)(MsimeSession *, const char *)) {
    msime_clear(s);
    type_letters(s, input);
    CHECK(op(s, text.c_str()) == 1);
    msime_clear(s);
}

void promote_moves_one_step_or_to_fifth(int argc, char **argv) {
    Fixture fixture(argc, argv, "adjust_promote");
    MsimeSession *s = fixture.s;
    CHECK(head(s, "gongshi", 8) == joined({"公式", "共识", "公示", "攻势", "公事", "工时", "公视", "共事"}));
    choose(s, "gongshi", "工时");
    CHECK(head(s, "gongshi", 6) == joined({"公式", "共识", "公示", "攻势", "工时", "公事"}));

    use_fresh_data(s, "adjust_promote_third");
    choose(s, "gongshi", "公示");
    CHECK(head(s, "gongshi", 4) == joined({"公式", "公示", "共识", "攻势"}));

    use_fresh_data(s, "adjust_promote_eighth");
    choose(s, "gongshi", "共事");
    CHECK(head(s, "gongshi", 6) == joined({"公式", "共识", "公示", "攻势", "共事", "公事"}));
}

void repeated_selections_keep_climbing_and_survive_a_restart(int argc, char **argv) {
    Fixture fixture(argc, argv, "adjust_climb");
    MsimeSession *s = fixture.s;
    for (int i = 0; i < 5; ++i) choose(s, "gongshi", "工时");
    CHECK(head(s, "gongshi", 1) == "工时");
    use_fresh_data(s, "adjust_climb_other");
    CHECK(head(s, "gongshi", 1) == "公式");
    CHECK(msime_set_user_data(s, fixture.user_data.c_str()) == 1);
    CHECK(head(s, "gongshi", 2) == joined({"工时", "公式"}));
}

void pin_goes_to_the_top_and_later_choices_can_pass_it(int argc, char **argv) {
    Fixture fixture(argc, argv, "adjust_pin");
    MsimeSession *s = fixture.s;
    act(s, "gongshi", "公事", msime_pin_candidate);
    CHECK(head(s, "gongshi", 3) == joined({"公事", "公式", "共识"}));
    act(s, "gongshi", "工时", msime_pin_candidate);
    CHECK(head(s, "gongshi", 3) == joined({"工时", "公事", "公式"}));
    use_fresh_data(s, "adjust_pin_then_choose");
    act(s, "gongshi", "公事", msime_pin_candidate);
    choose(s, "gongshi", "公式");
    CHECK(head(s, "gongshi", 2) == joined({"公式", "公事"}));
}

void a_deleted_word_stays_gone_until_it_is_added_again(int argc, char **argv) {
    Fixture fixture(argc, argv, "adjust_delete");
    MsimeSession *s = fixture.s;
    CHECK(head(s, "nihao", 4) == joined({"你好", "你号", "拟好", "泥蒿"}));
    act(s, "nihao", "泥蒿", msime_delete_candidate);
    CHECK(head(s, "nihao", 3) == joined({"你好", "你号", "拟好"}));
    CHECK(!has_candidate(s, "泥蒿"));

    use_fresh_data(s, "adjust_delete_other");
    CHECK(msime_set_user_data(s, fixture.user_data.c_str()) == 1);
    head(s, "nihao", 1);
    CHECK(!has_candidate(s, "泥蒿"));

    CHECK(msime_user_add_word(s, "ni'hao", "泥蒿") == 1);
    head(s, "nihao", 1);
    CHECK(has_candidate(s, "泥蒿"));
}

void a_deleted_word_is_not_used_by_sentences_or_abbreviations(int argc, char **argv) {
    Fixture fixture(argc, argv, "adjust_delete_everywhere");
    MsimeSession *s = fixture.s;
    act(s, "shijie", "世界", msime_delete_candidate);
    for (const char *input : {"shijie", "sj", "nihaoshijie", "shijienihao"}) {
        msime_clear(s);
        type_letters(s, input);
        for (int i = 0; i < msime_candidate_count(s); ++i) {
            CHECK(std::string(msime_candidate_text(s, i)).find("世界") == std::string::npos ||
                  std::string(msime_candidate_text(s, i)) != "世界");
        }
        CHECK(!has_candidate(s, "世界"));
    }
}

void a_single_character_can_only_lose_what_was_learned(int argc, char **argv) {
    Fixture fixture(argc, argv, "adjust_single");
    MsimeSession *s = fixture.s;
    const std::string before = head(s, "shi", 6);
    const std::string third = msime_candidate_text(s, 2);
    CHECK(msime_delete_candidate(s, third.c_str()) == 0);
    choose(s, "shi", third);
    CHECK(head(s, "shi", 6) != before);
    act(s, "shi", third, msime_delete_candidate);
    CHECK(head(s, "shi", 6) == before);
}

void an_added_word_ranks_like_a_dictionary_word(int argc, char **argv) {
    Fixture fixture(argc, argv, "adjust_added");
    MsimeSession *s = fixture.s;
    CHECK(msime_user_add_word(s, "nu'ran'pei", "水杉杉") == 1);
    head(s, "nuranpei", 1);
    CHECK(has_candidate(s, "水杉杉"));
    head(s, "nrp", 1);
    CHECK(has_candidate(s, "水杉杉"));
    CHECK(msime_user_word_count(s) == 1);
    CHECK(msime_user_word_weight(s, 0) == 10);
    CHECK(msime_user_remove_word(s, "水杉杉") == 1);
    head(s, "nuranpei", 1);
    CHECK(!has_candidate(s, "水杉杉"));
}

void learning_off_changes_nothing_but_pinning_still_works(int argc, char **argv) {
    Fixture fixture(argc, argv, "adjust_off");
    MsimeSession *s = fixture.s;
    msime_set_option(s, 10, 0);
    choose(s, "gongshi", "工时");
    CHECK(head(s, "gongshi", 6) == joined({"公式", "共识", "公示", "攻势", "公事", "工时"}));
    act(s, "gongshi", "工时", msime_pin_candidate);
    CHECK(head(s, "gongshi", 1) == "工时");
}

void set(MsimeSession *s, const char *key, int value) {
    CHECK(msime_set_option_by_key(s, key, value) != 0);
}

void each_mode_moves_the_chosen_word_to_its_own_place(int argc, char **argv) {
    Fixture fixture(argc, argv, "adjust_modes");
    MsimeSession *s = fixture.s;
    const struct {
        int mode;
        int step;
        const char *chosen;
        std::string expected;
        int count;
    } rows[] = {
        {0, 1, "工时", joined({"公式", "共识", "公示", "攻势", "公事", "工时"}), 6},
        {1, 1, "工时", joined({"工时", "公式", "共识", "公示"}), 4},
        {2, 1, "工时", joined({"公式", "共识", "工时", "公示", "攻势", "公事"}), 6},
        {3, 1, "共事", joined({"公式", "共识", "公示", "攻势", "公事", "工时", "共事", "公视"}), 8},
        {3, 6, "工时", joined({"工时", "公式", "共识", "公示"}), 4},
    };
    int run = 0;
    for (const auto &row : rows) {
        use_fresh_data(s, "adjust_modes_" + std::to_string(run++));
        set(s, "frequency_adjustment.mode", row.mode);
        set(s, "frequency_adjustment.linear_step", row.step);
        choose(s, "gongshi", row.chosen);
        CHECK(head(s, "gongshi", row.count) == row.expected);
    }
}

void the_trigger_count_is_kept_across_a_restart(int argc, char **argv) {
    Fixture fixture(argc, argv, "adjust_trigger");
    MsimeSession *s = fixture.s;
    set(s, "frequency_adjustment.trigger_count", 3);
    choose(s, "gongshi", "工时");
    choose(s, "gongshi", "工时");
    CHECK(head(s, "gongshi", 6) == joined({"公式", "共识", "公示", "攻势", "公事", "工时"}));
    use_fresh_data(s, "adjust_trigger_other");
    CHECK(msime_set_user_data(s, fixture.user_data.c_str()) == 1);
    choose(s, "gongshi", "工时");
    CHECK(head(s, "gongshi", 6) == joined({"公式", "共识", "公示", "攻势", "工时", "公事"}));
}

std::string code_with_several_words(const std::string &path) {
    msime::Dictionary wubi;
    CHECK(wubi.load(path));
    for (const auto *item : wubi.lookup_raw_prefix("g", 4000)) {
        if (item->key.size() == 4 && item->key.find('z') == std::string::npos && wubi.lookup(item->key).size() > 1) {
            return item->key;
        }
    }
    return {};
}

void wubi_keeps_table_order_unless_its_own_mode_says_otherwise(int argc, char **argv) {
    Fixture fixture(argc, argv, "adjust_wubi");
    MsimeSession *s = fixture.s;
    const std::string table = fixture.dict_dir + "/wubi86.msd";
    CHECK(msime_load_wubi_dict(s, table.c_str()) == 1);
    msime_set_scheme(s, 3);
    const std::string code = code_with_several_words(table);
    const std::string before = head(s, code, 2);
    const std::string second = msime_candidate_text(s, 1);
    choose(s, code, second);
    CHECK(head(s, code, 2) == before);
    set(s, "frequency_adjustment.wubi_mode", 1);
    choose(s, code, second);
    CHECK(head(s, code, 1) == second);
}

void the_wubi_version_does_not_depend_on_the_file_extension(int argc, char **argv) {
    Fixture fixture(argc, argv, "adjust_wubi_version");
    MsimeSession *s = fixture.s;
    const std::string table = fixture.dict_dir + "/wubi86.msd";
    const std::string renamed = "adjust_wubi_version_tables/wubi98.msd";
    std::filesystem::create_directories("adjust_wubi_version_tables");
    std::filesystem::copy_file(table, renamed, std::filesystem::copy_options::overwrite_existing);
    const std::string code = code_with_several_words(table);
    msime_set_scheme(s, 3);
    set(s, "frequency_adjustment.wubi_mode", 1);
    CHECK(msime_load_wubi_dict(s, renamed.c_str()) == 1);
    const std::string before = head(s, code, 2);
    const std::string second = msime_candidate_text(s, 1);
    choose(s, code, second);
    CHECK(head(s, code, 1) == second);
    CHECK(msime_load_wubi_dict(s, table.c_str()) == 1);
    CHECK(head(s, code, 2) == before);
    std::filesystem::remove_all("adjust_wubi_version_tables");
}

void a_newer_dictionary_weight_wins_only_over_learned_records() {
    using msime::learning::Origin;
    msime::UserWord word;
    word.weight = 500 * msime::learning::kWeightUnit;
    word.dictionary_weight = 100 * msime::learning::kWeightUnit;
    word.origin = Origin::Learned;
    CHECK(msime::effective_weight(word, 100) == word.weight);
    CHECK(msime::effective_weight(word, 300) == word.weight);
    CHECK(msime::effective_weight(word, 900) == 900 * msime::learning::kWeightUnit);
    word.origin = Origin::Added;
    CHECK(msime::effective_weight(word, 900) == word.weight);
    word.origin = Origin::Temporary;
    CHECK(msime::effective_weight(word, 900) == 900 * msime::learning::kWeightUnit);
    CHECK(msime::effective_weight(word, 0) == word.weight);
}

} // namespace

int main(int argc, char **argv) {
    promote_moves_one_step_or_to_fifth(argc, argv);
    repeated_selections_keep_climbing_and_survive_a_restart(argc, argv);
    pin_goes_to_the_top_and_later_choices_can_pass_it(argc, argv);
    a_deleted_word_stays_gone_until_it_is_added_again(argc, argv);
    a_deleted_word_is_not_used_by_sentences_or_abbreviations(argc, argv);
    a_single_character_can_only_lose_what_was_learned(argc, argv);
    an_added_word_ranks_like_a_dictionary_word(argc, argv);
    learning_off_changes_nothing_but_pinning_still_works(argc, argv);
    each_mode_moves_the_chosen_word_to_its_own_place(argc, argv);
    the_trigger_count_is_kept_across_a_restart(argc, argv);
    wubi_keeps_table_order_unless_its_own_mode_says_otherwise(argc, argv);
    the_wubi_version_does_not_depend_on_the_file_extension(argc, argv);
    a_newer_dictionary_weight_wins_only_over_learned_records();
    return report();
}
