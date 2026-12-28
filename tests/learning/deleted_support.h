#pragma once

#include "grid_fixture.h"
#include "msime/capi/dictionary.h"

namespace deleted_support {

inline grid_fixture::Words words() {
    grid_fixture::Words words;
    words.pinyin = {{"wo", "我", 500},       {"shi", "是", 500},      {"shi", "士", 100},
                    {"de", "的", 500},       {"peng", "朋", 100},     {"peng", "碰", 80},
                    {"gou", "购", 100},      {"gou", "够", 90},       {"de'shi", "的士", 400},
                    {"shi'de", "是的", 500}, {"wo'shi", "我是", 600}, {"xue'sheng", "学生", 500},
                    {"xue", "学", 100},      {"sheng", "生", 100},    {"zhan'lve", "战略", 500},
                    {"zhan", "展", 100},     {"lve", "略", 100},      {"tu", "图", 100}};
    return words;
}

inline bool shows(MsimeSession *s, const std::string &part) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_text(s, i)).find(part) != std::string::npos) return true;
    }
    return false;
}

inline bool has_sentence(MsimeSession *s) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_source(s, i)) == "sentence") return true;
    }
    return false;
}

inline void forget(MsimeSession *s, const char *key, const char *text) {
    CHECK(msime_dictionary_delete(s, 0, key, text) == 0);
}

} // namespace deleted_support
