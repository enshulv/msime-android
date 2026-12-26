#pragma once

#include "msime/capi/helpcode.h"
#include "support.h"

#include <fstream>
#include <initializer_list>
#include <vector>

inline const char *const kFixtureCodes = "啊=ka\n阿=ek\n锕=ja\n嗄=kx\n吖=ky\n呵=kk\n姨=ny\n依=ry\n以=rd\n义=di\n"
                                         "们=rm\n蒿=cg\n泥=dn\n你=re\n拟=fy\n好=nz\n号=kk\n实=bt\n是=op\n时=oc\n"
                                         "事=aa\n十=av\n石=aw\n世=ae\n式=qx\n";

inline std::string write_table(const std::string &name, const std::string &body) {
    const std::string path = name + "_codes.txt";
    std::ofstream(path, std::ios::binary) << body;
    return path;
}

inline void turn_on(MsimeSession *s, std::initializer_list<const char *> keys, int value = 1) {
    for (const char *key : keys) CHECK(msime_set_option_by_key(s, key, value) == 1);
}

inline void type_keys(MsimeSession *s, const std::string &keys) {
    msime_clear(s);
    for (char ch : keys) msime_input_letter(s, ch);
}

inline bool has_code(MsimeSession *s) {
    msime_reading_count(s);
    return msime_reading_has_helpcode(s) == 1;
}

inline std::string syllable(MsimeSession *s, int index) {
    msime_reading_count(s);
    return msime_reading_syllable(s, index);
}

inline int position_of(MsimeSession *s, const std::string &text) {
    const int count = msime_candidate_count(s);
    for (int i = 0; i < count; ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

inline bool before(MsimeSession *s, const std::string &first, const std::string &second) {
    const int a = position_of(s, first);
    const int b = position_of(s, second);
    return a >= 0 && (b < 0 || a < b);
}

inline std::string top(MsimeSession *s) {
    return msime_candidate_count(s) > 0 ? msime_candidate_text(s, 0) : "";
}

inline std::vector<std::string> word_candidates(MsimeSession *s) {
    std::vector<std::string> out;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        const std::string source = msime_candidate_source(s, i);
        if (source != "kaomoji" && source != "emoji" && source != "english")
            out.emplace_back(msime_candidate_text(s, i));
    }
    return out;
}

inline std::vector<std::string> all_candidates(MsimeSession *s) {
    std::vector<std::string> out;
    for (int i = 0; i < msime_candidate_count(s); ++i) out.emplace_back(msime_candidate_text(s, i));
    return out;
}
