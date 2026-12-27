#pragma once

#include "msime/capi/modes.h"
#include "support.h"

#include <vector>

inline std::vector<std::string> texts(MsimeSession *s, int limit = 1000) {
    std::vector<std::string> out;
    for (int i = 0; i < msime_candidate_count(s) && i < limit; ++i) out.push_back(msime_candidate_text(s, i));
    return out;
}

inline void type_keys(MsimeSession *s, const std::string &keys) {
    for (char ch : keys) {
        if (ch >= '0' && ch <= '9') {
            msime_input_digit(s, ch);
        } else {
            msime_input_letter(s, ch);
        }
    }
}

inline void enter_keys(MsimeSession *s, const std::string &keys) {
    msime_clear(s);
    type_keys(s, keys);
}

#define CHECK_LIST(session, ...)                                                                                       \
    do {                                                                                                               \
        const std::vector<std::string> keys_then_texts{__VA_ARGS__};                                                   \
        const std::string &keys = keys_then_texts.front();                                                             \
        const std::vector<std::string> expected(keys_then_texts.begin() + 1, keys_then_texts.end());                   \
        enter_keys(session, keys);                                                                                     \
        if (texts(session) != expected) {                                                                              \
            std::printf("FAIL %s:%d: %s -> %s\n", __FILE__, __LINE__, keys.c_str(),                                    \
                        join_candidates(session, 32).c_str());                                                         \
            ++g_failures;                                                                                              \
        }                                                                                                              \
    } while (0)

#define CHECK_PREFIX(session, keys, ...)                                                                               \
    do {                                                                                                               \
        enter_keys(session, keys);                                                                                     \
        const std::vector<std::string> expected{__VA_ARGS__};                                                          \
        if (texts(session, static_cast<int>(expected.size())) != expected) {                                           \
            std::printf("FAIL %s:%d: %s -> %s\n", __FILE__, __LINE__, std::string(keys).c_str(),                       \
                        join_candidates(session, 32).c_str());                                                         \
            ++g_failures;                                                                                              \
        }                                                                                                              \
    } while (0)

inline bool by_mode(MsimeSession *s) {
    msime_reading_count(s);
    return msime_reading_taken_by_mode(s) == 1;
}
