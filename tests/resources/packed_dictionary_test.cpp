#include "../support.h"
#include "msime/resources/packed_dictionary.h"

#include <algorithm>
#include <cstdio>
#include <fstream>
#include <iterator>
#include <string>
#include <vector>

using msime::resources::Integrity;
using msime::resources::OpenResult;
using msime::resources::PackedDictionary;
using msime::resources::PackedEntry;

namespace {

const std::string kFixture = std::string(MSIME_FIXTURE_DIR) + "/fixture.msd";
constexpr int kFiller = 1500;

std::vector<std::string> texts(const std::vector<PackedEntry> &entries) {
    std::vector<std::string> out;
    for (const auto &entry : entries) out.push_back(entry.text);
    return out;
}

using Texts = std::vector<std::string>;

std::string slurp(const std::string &path) {
    std::ifstream in(path, std::ios::binary);
    return std::string((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
}

OpenResult open_bytes(const std::string &bytes, Integrity integrity = Integrity::kVerify) {
    const std::string path = "packed_dictionary_case.msd";
    std::ofstream(path, std::ios::binary | std::ios::trunc) << bytes;
    PackedDictionary dictionary;
    const OpenResult result = dictionary.open(path, integrity);
    CHECK(dictionary.is_open() == (result == OpenResult::kOk));
    std::remove(path.c_str());
    return result;
}

void exact_and_alias(const PackedDictionary &d) {
    CHECK(d.size() == kFiller + 10);
    CHECK(texts(d.lookup("ni", 10)) == (Texts{"你", "尼"}));
    CHECK(texts(d.lookup("ni", 1)) == (Texts{"你"}));
    CHECK(texts(d.lookup("ni'hao", 10)) == (Texts{"你好", "拟好"}));
    CHECK(d.lookup("n", 10).empty());
    CHECK(d.lookup("ni'", 10).empty());
    CHECK(d.lookup("", 10).empty());
    CHECK(d.lookup("zzzz", 10).empty());
    CHECK(d.lookup("a", 10).empty());
    CHECK(d.lookup("ni", 0).empty());
    const auto ma = d.lookup("ma", 10);
    CHECK(ma.size() == 2);
    CHECK(ma.size() == 2 && ma[0].text == "马" && ma[0].weight == 40 && ma[0].flags == 0 && ma[0].note.empty());
    CHECK(ma.size() == 2 && ma[1].text == "妈" && ma[1].flags == 1 && ma[1].note == "ma1" && ma[1].code == "ma");
    const auto the = d.lookup("the", 1);
    CHECK(the.size() == 1 && the[0].weight == 23135851162LL);
    CHECK(texts(d.lookup("ㄋㄧˇ ㄏㄠˇ", 4)) == (Texts{"你好"}));
    CHECK(d.lookup("long" + std::string(200, 'a'), 4).size() == 1);
    const auto nh = d.lookup_alias("nh", 10);
    CHECK(texts(nh) == (Texts{"男孩", "你好", "拟好"}));
    CHECK(!nh.empty() && nh[0].code == "nan'hai");
    CHECK(texts(d.lookup_alias("nh", 2)) == (Texts{"男孩", "你好"}));
    CHECK(d.lookup_alias("zz", 10).empty());
}

void prefix(const PackedDictionary &d) {
    CHECK(texts(d.lookup_prefix("ni'", 10)) == (Texts{"你好", "拟好"}));
    CHECK(texts(d.lookup_prefix("ni", 3)) == (Texts{"你", "尼", "你好"}));
    CHECK(texts(d.lookup_prefix("n", 3)) == (Texts{"你", "尼", "男孩"}));
    CHECK(d.lookup_prefix("q", 10).empty());
    CHECK(d.lookup_prefix("nz", 10).empty());
    CHECK(d.lookup_prefix("ni", 0).empty());
    const auto all = d.lookup_prefix("", 3);
    CHECK(all.size() == 3 && all[0].text == "the");

    for (const std::string stem : {"p", "p0", "p07", "p149", "p1499"}) {
        std::vector<std::pair<int, std::string>> expected;
        for (int i = 0; i < kFiller; ++i) {
            char code[16];
            std::snprintf(code, sizeof code, "p%04d", i);
            if (std::string(code).compare(0, stem.size(), stem) == 0) expected.emplace_back((i * 7919) % 1000, code);
        }
        std::sort(expected.begin(), expected.end(), [](const auto &a, const auto &b) {
            return a.first != b.first ? a.first > b.first : a.second < b.second;
        });
        if (expected.size() > 25) expected.resize(25);
        const auto got = d.lookup_prefix(stem, 25);
        CHECK(got.size() == expected.size());
        for (size_t i = 0; i < got.size() && i < expected.size(); ++i) {
            CHECK(got[i].code == expected[i].second && got[i].weight == expected[i].first);
        }
    }
}

void filtered(const PackedDictionary &d) {
    const auto hao = [](std::string_view code) { return code == "ni'hao"; };
    CHECK(texts(d.lookup_alias("nh", 10, hao)) == (Texts{"你好", "拟好"}));
    CHECK(texts(d.lookup_alias("nh", 1, hao)) == (Texts{"你好"}));
    CHECK(d.lookup_alias("nh", 10, [](std::string_view) { return false; }).empty());
    CHECK(texts(d.lookup_prefix("n", 3, hao)) == (Texts{"你好", "拟好"}));
    CHECK(texts(d.lookup_prefix("p", 2, [](std::string_view code) { return code.back() == '3'; })) ==
          texts(d.lookup_prefix("p", 2, [](std::string_view code) { return code[4] == '3'; })));
    for (const char *present : {"", "n", "ni", "ni'", "ni'hao", "p", "p149", "p1499", "the", "ㄋ"}) {
        CHECK(d.has_prefix(present));
    }
    for (const char *absent : {"0", "nj", "ni'haoo", "p15", "thf", "zzzz", "\xff"}) CHECK(!d.has_prefix(absent));
    for (int i = 0; i < kFiller; ++i) {
        char code[16];
        std::snprintf(code, sizeof code, "p%04d", i);
        CHECK(d.has_prefix(code));
    }
}

void reverse(const PackedDictionary &d) {
    const auto found = d.lookup_text("你好", 10);
    CHECK(found.size() == 2);
    CHECK(found.size() == 2 && found[0].code == "ni'hao" && found[1].code == "ㄋㄧˇ ㄏㄠˇ");
    CHECK(d.lookup_text("你好", 1).size() == 1);
    CHECK(d.lookup_text("ma1", 10).empty());
    CHECK(d.lookup_text("不存在", 10).empty());
    CHECK(d.lookup_text("", 10).empty());
    const auto w3 = d.lookup_text("w3", 10);
    CHECK(w3.size() == 3);
    CHECK(w3.size() == 3 && w3[0].code == "p0003" && w3[1].code == "p0703" && w3[2].code == "p1403");
}

void damaged_files() {
    const std::string good = slurp(kFixture);
    CHECK(good.size() > 4096);
    CHECK(open_bytes(good) == OpenResult::kOk);

    PackedDictionary missing;
    CHECK(missing.open("no/such/file.msd") == OpenResult::kUnreadable);
    CHECK(open_bytes("") == OpenResult::kTruncated);
    CHECK(open_bytes(good.substr(0, 7)) == OpenResult::kTruncated);
    CHECK(open_bytes(good.substr(0, 40)) == OpenResult::kTruncated);
    CHECK(open_bytes(good.substr(0, good.size() / 2)) == OpenResult::kTruncated);
    CHECK(open_bytes(good.substr(0, good.size() - 1)) == OpenResult::kTruncated);
    CHECK(open_bytes(good + "x") == OpenResult::kCorrupt);

    std::string other_magic = good;
    other_magic[0] = 'X';
    CHECK(open_bytes(other_magic) == OpenResult::kNotADictionary);
    CHECK(open_bytes(std::string("MSIME_D1") + std::string(200, '\0')) == OpenResult::kNotADictionary);

    std::string newer = good;
    newer[8] = 2;
    CHECK(open_bytes(newer) == OpenResult::kUnsupportedVersion);

    for (size_t at = 12; at < good.size(); at += 977) {
        std::string flipped = good;
        flipped[at] = static_cast<char>(flipped[at] ^ 0x40);
        CHECK(open_bytes(flipped) != OpenResult::kOk);
    }
    std::string last = good;
    last.back() = static_cast<char>(last.back() ^ 1);
    CHECK(open_bytes(last) == OpenResult::kCorrupt);
}

void unverified_damage_stays_in_bounds() {
    const std::string good = slurp(kFixture);
    for (size_t at = 56; at < good.size(); at += 131) {
        std::string broken = good;
        broken[at] = static_cast<char>(0xff);
        const std::string path = "packed_dictionary_fuzz.msd";
        std::ofstream(path, std::ios::binary | std::ios::trunc) << broken;
        PackedDictionary d;
        if (d.open(path, Integrity::kAssumeVerified) == OpenResult::kOk) {
            for (const char *code : {"ni", "ni'hao", "p0700", "the"}) {
                d.lookup(code, 8);
                d.lookup_alias(code, 8);
                d.lookup_prefix(code, 8);
                d.has_prefix(code);
            }
            d.lookup_prefix("p", 16);
            d.lookup_alias("nh", 8);
            d.lookup_text("你好", 8);
            d.lookup_text("w3", 8);
        }
        std::remove(path.c_str());
    }
}

} // namespace

int main() {
    PackedDictionary d;
    CHECK(d.open(kFixture) == OpenResult::kOk);
    CHECK(d.is_open());
    if (d.is_open()) {
        exact_and_alias(d);
        prefix(d);
        filtered(d);
        reverse(d);
    }
    d.close();
    CHECK(!d.is_open());
    CHECK(d.lookup("ni", 4).empty());
    CHECK(d.lookup_prefix("n", 4).empty());
    CHECK(!d.has_prefix("n"));
    CHECK(d.lookup_text("你", 4).empty());
    damaged_files();
    unverified_damage_stays_in_bounds();
    return report();
}
