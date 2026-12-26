#pragma once

#include "support.h"

#include <string>

struct WubiFixture : Fixture {
    std::string table86;
    std::string table98;

    WubiFixture(int argc, char **argv, const std::string &name)
        : Fixture(argc, argv, name), table86(MSIME_FIXTURE_DIR "/wubi86_fixture.msd"),
          table98(MSIME_FIXTURE_DIR "/wubi98_fixture.msd") {
        CHECK(msime_load_wubi_dict(s, table86.c_str()) == 1);
        msime_set_scheme(s, 3);
    }

    void option(const char *key, int value) { CHECK(msime_set_option_by_key(s, key, value) == 1); }

    std::string type(const std::string &keys) {
        std::string committed;
        for (char ch : keys) {
            if (msime_input_letter(s, ch)) committed += msime_key_commit(s);
        }
        return committed;
    }

    std::string enter(const std::string &keys) {
        msime_clear(s);
        return type(keys);
    }

    std::string raw() const { return msime_raw(s); }

    std::string first() const { return msime_candidate_count(s) ? msime_candidate_text(s, 0) : ""; }

    int find(const std::string &text) const {
        for (int i = 0; i < msime_candidate_count(s); ++i) {
            if (text == msime_candidate_text(s, i)) return i;
        }
        return -1;
    }

    std::string annotation(const std::string &text) const {
        const int at = find(text);
        return at < 0 ? "<absent>" : msime_candidate_annotation(s, at);
    }

    bool only_raw(const std::string &literal) const {
        return msime_candidate_count(s) == 1 && first() == literal &&
               std::string(msime_candidate_source(s, 0)) == "raw";
    }
};
