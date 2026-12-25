#pragma once

#include "support.h"

#include <cstdint>
#include <cstdio>
#include <fstream>
#include <string>
#include <vector>

struct CodeRow {
    std::string code;
    std::string text;
    int32_t weight;
};

inline void write_code_table(const std::string &path, const std::vector<CodeRow> &rows) {
    std::ofstream out(path, std::ios::binary);
    auto little = [&out](uint32_t value, int bytes) {
        for (int i = 0; i < bytes; ++i) out.put(static_cast<char>((value >> (8 * i)) & 0xFF));
    };
    auto text = [&out, &little](const std::string &value) {
        little(static_cast<uint32_t>(value.size()), 2);
        out.write(value.data(), static_cast<std::streamsize>(value.size()));
    };
    out.write("MSIME_D1", 8);
    little(1, 4);
    little(static_cast<uint32_t>(rows.size()), 4);
    for (const auto &row : rows) {
        text(row.code);
        text("");
        text(row.text);
        little(static_cast<uint32_t>(row.weight), 4);
    }
}

inline std::vector<CodeRow> wubi86_rows() {
    return {
        {"k", "口", 90},       {"k", "中", 100},         {"ka", "呀", 80},         {"kb", "啊", 70},
        {"kc", "吧", 60},      {"ka", "呵", 75},         {"kaa", "嘎", 999},       {"wq", "你", 100},
        {"wqa", "低", 90},     {"wqb", "爷", 80},        {"wqvb", "你好", 100},    {"wqvb", "您好", 90},
        {"wqvc", "爹妈", 80},  {"wqvd", "依然如故", 70}, {"vbg", "好", 100},       {"vbga", "好弄", 90},
        {"vbv", "女", 40},     {"hao", "虚", 100},       {"wo", "伙", 100},        {"wftc", "什么", 100},
        {"eedc", "朋友", 100}, {"jney", "电脑", 100},    {"jney", "日居月诸", 90}, {"jney", "早已脱离", 80},
        {"khlg", "中国", 100}, {"khlg", "跨国", 90},     {"khlg", "跑车", 80},     {"tt", "笔", 100},
        {"aq", "区", 100},     {"bq", "隐", 100},        {"cq", "允", 100},        {"khk", "中", 100},
        {"trnt", "我", 100},   {"haox", "测试", 100},    {"q", "我", 100},
    };
}

inline std::vector<CodeRow> wubi98_rows() {
    return {
        {"tt", "秩", 100},
        {"trny", "我", 100},
        {"khk", "中", 100},
        {"wftc", "什么", 100},
    };
}

struct WubiFixture : Fixture {
    std::string table86;
    std::string table98;

    WubiFixture(int argc, char **argv, const std::string &name)
        : Fixture(argc, argv, name), table86(name + "_86.dict"), table98(name + "_98.dict") {
        write_code_table(table86, wubi86_rows());
        write_code_table(table98, wubi98_rows());
        CHECK(msime_load_wubi_dict(s, table86.c_str()) == 1);
        msime_set_scheme(s, 3);
    }

    ~WubiFixture() {
        std::remove(table86.c_str());
        std::remove(table98.c_str());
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
