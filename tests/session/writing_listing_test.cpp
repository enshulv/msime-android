#include "support.h"

#include <fstream>
#include <iterator>
#include <set>

static int find(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

static int times(MsimeSession *s, const std::string &text) {
    int found = 0;
    for (int i = 0; i < msime_candidate_count(s); ++i) found += text == msime_candidate_text(s, i) ? 1 : 0;
    return found;
}

static bool all_distinct(MsimeSession *s) {
    std::set<std::string> seen;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (!seen.insert(msime_candidate_text(s, i)).second) return false;
    }
    return true;
}

static std::string journal(const std::string &directory) {
    std::ifstream in(directory + "/journal.tsv", std::ios::binary);
    return {std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
}

static void set(MsimeSession *s, const char *key, int value) {
    CHECK(msime_set_option_by_key(s, key, value) == 1);
}

static void retype(MsimeSession *s, const std::string &letters) {
    msime_clear(s);
    type_letters(s, letters);
}

static void pick(MsimeSession *s, const std::string &letters, const std::string &writing) {
    retype(s, letters);
    const int at = find(s, writing);
    CHECK(at >= 0);
    CHECK(std::string(msime_select(s, at)) == writing);
}

static bool before(MsimeSession *s, const std::string &first, const std::string &second) {
    const int a = find(s, first);
    const int b = find(s, second);
    return a >= 0 && b >= 0 && a < b;
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "writing_listing");
        MsimeSession *s = fixture.s;
        set(s, "input.character_set", 1);
        msime_set_region(s, "TW");

        retype(s, "fa");
        const int first = find(s, "發");
        CHECK(first >= 0);
        CHECK(std::string(msime_candidate_text(s, first + 1)) == "髮");
        CHECK(find(s, "发") == -1);
        CHECK(all_distinct(s));

        retype(s, "che");
        CHECK(times(s, "車") == 1);

        retype(s, "limian");
        CHECK(before(s, "裡面", "裏面"));
        msime_set_region(s, "HK");
        CHECK(before(s, "裏面", "裡面"));
        msime_set_region(s, "TW");

        set(s, "input.character_set", 0);
        retype(s, "fa");
        CHECK(times(s, "发") == 1);
    }
    {
        Fixture fixture(argc, argv, "writing_memory");
        MsimeSession *s = fixture.s;
        set(s, "input.character_set", 1);
        msime_set_region(s, "TW");

        pick(s, "limian", "裏面");
        retype(s, "limian");
        CHECK(before(s, "裏面", "裡面"));
        CHECK(journal(fixture.user_data).find("里面") != std::string::npos);
        const std::string stored = journal(fixture.user_data);
        CHECK(stored.find("\tlimian") != std::string::npos || stored.find("li'mian") != std::string::npos);

        CHECK(msime_set_user_data(s, fixture.user_data.c_str()) == 1);
        retype(s, "limian");
        CHECK(before(s, "裏面", "裡面"));

        set(s, "input.character_set", 0);
        retype(s, "limian");
        CHECK(times(s, "里面") == 1);
        set(s, "input.character_set", 1);
        retype(s, "limian");
        CHECK(before(s, "裏面", "裡面"));

        pick(s, "limian", "裡面");
        retype(s, "limian");
        CHECK(before(s, "裡面", "裏面"));

        retype(s, "limian");
        CHECK(msime_pin_candidate(s, "裏面") == 1);
        retype(s, "limian");
        CHECK(std::string(msime_candidate_text(s, 0)) == "裏面");

        CHECK(msime_delete_candidate(s, "裡面") == 1);
        retype(s, "limian");
        CHECK(find(s, "裏面") == -1);
        CHECK(find(s, "裡面") == -1);
        CHECK(msime_user_add_word(s, "li'mian", "里面") == 1);
        retype(s, "limian");
        CHECK(before(s, "裡面", "裏面"));
    }
    {
        Fixture fixture(argc, argv, "writing_memory_off");
        MsimeSession *s = fixture.s;
        set(s, "input.character_set", 1);
        msime_set_region(s, "TW");
        msime_set_option(s, 7, 0);
        set(s, "android.learning", 0);
        pick(s, "limian", "裏面");
        retype(s, "limian");
        CHECK(before(s, "裡面", "裏面"));
    }
    return report();
}
