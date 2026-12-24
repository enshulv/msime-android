#pragma once

#include "msime/capi.h"
#include "msime/capi/output.h"

#include <cstdio>
#include <filesystem>
#include <string>

inline int g_failures = 0;

#define CHECK(cond)                                                                                                    \
    do {                                                                                                               \
        if (!(cond)) {                                                                                                 \
            std::printf("FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond);                                                \
            ++g_failures;                                                                                              \
        }                                                                                                              \
    } while (0)

inline std::string join_candidates(MsimeSession *s, int limit = 8) {
    std::string out;
    int count = msime_candidate_count(s);
    for (int i = 0; i < count && i < limit; ++i) {
        if (!out.empty()) out += " | ";
        out += msime_candidate_text(s, i);
    }
    return out;
}

inline bool has_candidate(MsimeSession *s, const std::string &text) {
    int count = msime_candidate_count(s);
    for (int i = 0; i < count; ++i) {
        if (text == msime_candidate_text(s, i)) return true;
    }
    return false;
}

inline void type_letters(MsimeSession *s, const std::string &letters) {
    for (char ch : letters) msime_input_letter(s, ch);
}

inline void type_digits(MsimeSession *s, const std::string &digits) {
    for (char ch : digits) msime_input_digit(s, ch);
}

struct Fixture {
    std::string dict_dir;
    std::string user_data;
    MsimeSession *s;

    Fixture(int argc, char **argv, const std::string &name) {
        std::setvbuf(stdout, nullptr, _IONBF, 0);
        dict_dir = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
        const std::string pinyin_dict = dict_dir + "/pinyin.dict";
        const std::string english_dict = dict_dir + "/english.dict";
        user_data = name + "_userdata";
        std::filesystem::remove_all(user_data);
        s = msime_create();
        CHECK(msime_init(s, pinyin_dict.c_str(), english_dict.c_str(), user_data.c_str()) == 1);
        msime_set_scheme(s, 0);
        msime_set_option(s, 11, 1);
        msime_use_converter(s, msime_load_converter((dict_dir + "/../opencc").c_str()));
    }

    ~Fixture() {
        msime_destroy(s);
        std::filesystem::remove_all(user_data);
    }
};

inline int report() {
    if (g_failures == 0) {
        std::printf("ALL TESTS PASSED\n");
        return 0;
    }
    std::printf("%d FAILURES\n", g_failures);
    return 1;
}
