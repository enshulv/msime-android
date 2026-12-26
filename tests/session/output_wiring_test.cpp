#include "support.h"

#include "msime/output.h"

#include <fstream>
#include <iterator>

static int find(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

static std::string journal(const std::string &directory) {
    std::ifstream in(directory + "/journal.tsv", std::ios::binary);
    return {std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
}

static void set(MsimeSession *s, const char *key, int value) {
    CHECK(msime_set_option_by_key(s, key, value) == 1);
}

int main(int argc, char **argv) {
    {
        const msime::Converter converter =
            msime::Converter::load(std::string(argc > 1 ? argv[1] : "../../app/src/main/assets/dict") + "/../opencc");
        msime::OutputRules rules;
        rules.converter = &converter;
        rules.traditional = true;
        msime::Candidate word;
        word.text = "头发";
        word.source = msime::source::kQuickPhrase;
        CHECK(msime::display_text(word, rules) == "头发");
        word.source = msime::source::kQuanpin;
        CHECK(msime::display_text(word, rules) == "頭髮");
        rules.mode = msime::InputMode::Japanese;
        CHECK(msime::display_text(word, rules) == "头发");
    }
    {
        Fixture fixture(argc, argv, "output_wiring");
        MsimeSession *s = fixture.s;
        set(s, "input.character_set", 1);

        type_letters(s, "toufa");
        const int hair = find(s, "頭髮");
        CHECK(hair >= 0);
        CHECK(find(s, "头发") == -1);
        CHECK(std::string(msime_select(s, hair)) == "頭髮");

        type_letters(s, "toufa");
        CHECK(msime_pin_candidate(s, "頭髮") == 1);
        CHECK(std::string(msime_candidate_text(s, 0)) == "頭髮");
        CHECK(msime_delete_candidate(s, "頭髮") == 1);
        CHECK(journal(fixture.user_data).find("头发") != std::string::npos);
        CHECK(journal(fixture.user_data).find("頭髮") == std::string::npos);
        set(s, "input.character_set", 0);
        msime_clear(s);
        type_letters(s, "toufa");
        CHECK(find(s, "头发") == -1);
        set(s, "input.character_set", 1);
        msime_clear(s);

        msime_set_region(s, "HK");
        type_letters(s, "limian");
        CHECK(find(s, "裏面") >= 0);
        msime_set_region(s, "TW");
        CHECK(find(s, "裡面") >= 0);
        set(s, "input.character_set", 0);
        CHECK(find(s, "里面") >= 0);
        msime_clear(s);
    }
    {
        Fixture fixture(argc, argv, "output_wiring_late");
        MsimeSession *s = fixture.s;
        msime_use_converter(s, msime_load_converter("no-such-directory"));
        set(s, "input.character_set", 1);
        type_letters(s, "toufa");
        CHECK(find(s, "头发") >= 0);
        const unsigned long long version = msime_composition_version(s);
        msime_use_converter(s, msime_load_converter((fixture.dict_dir + "/../opencc").c_str()));
        CHECK(find(s, "頭髮") >= 0);
        CHECK(msime_composition_version(s) == version);
        msime_use_converter(nullptr, msime_load_converter("no-such-directory"));
        CHECK(std::string(msime_convert_text(s, "头发很干燥")) == "頭髮很乾燥");
        CHECK(std::string(msime_convert_text(s, "头发の")) == "头发の");
        set(s, "input.character_set", 0);
        CHECK(std::string(msime_convert_text(s, "头发")) == "头发");
        CHECK(std::string(msime_convert_text(nullptr, "头发")).empty());
        CHECK(std::string(msime_convert_text(s, nullptr)).empty());
        set(s, "android.full_width", 1);
        CHECK(std::string(msime_keyed_text(s, "1@")) == "１＠");
        set(s, "android.full_width", 0);
        CHECK(std::string(msime_keyed_text(s, "1@")) == "1@");
        CHECK(std::string(msime_keyed_text(nullptr, "1")).empty());
        CHECK(std::string(msime_simplified_text(s, "頭髮很乾燥")) == "头发很干燥");
        CHECK(std::string(msime_simplified_text(s, "头发")) == "头发");
        CHECK(std::string(msime_simplified_text(nullptr, "頭髮")).empty());
        CHECK(std::string(msime_simplified_text(s, nullptr)).empty());
    }
    {
        Fixture fixture(argc, argv, "output_wiring_width");
        MsimeSession *s = fixture.s;
        set(s, "android.full_width", 1);
        CHECK(std::string(msime_space(s)) == "　");
        type_letters(s, "nihao");
        CHECK(std::string(msime_commit_raw(s)) == "ｎｉｈａｏ");
        set(s, "input.chinese_ascii_spacing", 1);
        set(s, "input.chinese_ascii_spacing_within_word", 1);
        std::ofstream("output_wiring_words.tsv", std::ios::binary) << "ka'la'o'k\t卡拉OK\t3\n";
        CHECK(msime_import_user_dictionary(s, "output_wiring_words.tsv") == 1);
        type_letters(s, "kalaok");
        CHECK(find(s, "卡拉　ＯＫ") >= 0);
        set(s, "android.full_width", 0);
        CHECK(find(s, "卡拉 OK") >= 0);
        msime_clear(s);
        set(s, "android.full_width", 1);
        msime_set_mode(s, 1);
        CHECK(std::string(msime_space(s)) == " ");
        type_letters(s, "ni");
        CHECK(std::string(msime_commit_raw(s)) == "ni");
    }
    return report();
}
