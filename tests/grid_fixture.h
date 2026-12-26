#pragma once

#include "msd_writer.h"
#include "support.h"

#include "msime/resources/grid.h"

#include <cstdint>
#include <cstdio>
#include <filesystem>
#include <string>
#include <vector>

#define CHECK_TEXT(actual, expected)                                                                                   \
    do {                                                                                                               \
        const std::string got = (actual);                                                                              \
        if (got != (expected)) {                                                                                       \
            std::printf("FAIL %s:%d: %s gave \"%s\"\n", __FILE__, __LINE__, #actual, got.c_str());                     \
            ++g_failures;                                                                                              \
        }                                                                                                              \
    } while (0)

namespace grid_fixture {

struct Entry {
    std::string key;
    std::string text;
    int32_t weight;
};

inline std::string initials(const std::string &key) {
    std::string out;
    bool boundary = true;
    for (char ch : key) {
        if (boundary && ch != '\'') out.push_back(ch);
        boundary = ch == '\'';
    }
    return out;
}

inline void write_dictionary(const std::string &path, int version, const std::vector<Entry> &entries) {
    std::vector<msd_writer::Record> records;
    for (const auto &entry : entries) {
        records.push_back({entry.key, entry.text, entry.weight, version == 1 ? initials(entry.key) : std::string()});
    }
    CHECK(msd_writer::write(path, std::move(records)));
}

struct Words {
    std::vector<Entry> pinyin;
    std::vector<Entry> english;
};

inline Words words_a() {
    return {
        {{"ni", "你", 100}, {"mi", "米", 50}, {"hao", "好", 100}, {"ni'hao", "你好", 1000}},
        {{"ok", "ok", 900}, {"old", "old", 1000}, {"older", "older", 800}, {"ogham", "ogham", 0}, {"qq", "QQ", 500}}};
}

inline Words words_b() {
    return {{{"ge", "歌", 100},
             {"gen", "根", 1000},
             {"ge'men", "哥们", 100000},
             {"gan'en", "感恩", 1000},
             {"hen'e", "很饿", 100},
             {"hen'duo", "很多", 200},
             {"wo'men'jin'tian", "我们今天", 10000},
             {"wo'men'jin'ti", "我们今提", 100}},
            {}};
}

inline Words words_c() {
    return {{{"ni", "你", 100},
             {"ni", "拟", 80},
             {"ni", "逆", 60},
             {"hao", "好", 100},
             {"hao", "号", 80},
             {"ni'hao", "你好", 1000},
             {"ni'hao", "拟好", 800},
             {"ni'hao", "逆好", 600}},
            {}};
}

struct Session {
    std::string prefix;
    MsimeSession *s;

    Session(const std::string &name, const Words &words) : prefix(name) {
        std::setvbuf(stdout, nullptr, _IONBF, 0);
        write_dictionary(prefix + "_pinyin.dict", 1, words.pinyin);
        write_dictionary(prefix + "_english.dict", 2, words.english);
        std::filesystem::remove_all(prefix + "_user.dict");
        s = msime_create();
        CHECK(msime_init(s, (prefix + "_pinyin.dict").c_str(), (prefix + "_english.dict").c_str(),
                         (prefix + "_user.dict").c_str()) == 1);
        msime_set_scheme(s, 2);
        msime_set_grid(s, 0);
    }

    ~Session() {
        msime_destroy(s);
        for (const char *suffix : {"_pinyin.dict", "_english.dict", "_user.dict"}) {
            std::filesystem::remove_all(prefix + suffix);
        }
    }

    Session(const Session &) = delete;
    Session &operator=(const Session &) = delete;
};

inline std::string list(MsimeSession *s, int limit = 16) {
    return join_candidates(s, limit);
}

inline void type(MsimeSession *s, const std::string &keys) {
    for (char ch : keys) {
        if (ch >= '0' && ch <= '9') {
            msime_input_digit(s, ch);
        } else {
            msime_input_letter(s, ch);
        }
    }
}

inline std::string typed(MsimeSession *s, const std::string &keys) {
    msime_clear(s);
    type(s, keys);
    return list(s);
}

} // namespace grid_fixture
