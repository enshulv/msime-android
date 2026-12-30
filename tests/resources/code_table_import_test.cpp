/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
#include "support.h"

#include "msime/capi/wubi.h"
#include "msime/resources/code_table_import.h"
#include "msime/resources/packed_dictionary.h"

#include <filesystem>
#include <fstream>
#include <sstream>
#include <string>
#include <vector>

using msime::resources::CodeTableImport;
using msime::resources::CodeTableLimits;
using msime::resources::import_code_table;
using msime::resources::PackedDictionary;
using msime::resources::TableProblem;

namespace {

namespace fs = std::filesystem;

const std::string kWork = "code_table_import_work";

std::string write_source(const std::string &content) {
    const std::string path = kWork + "/source.txt";
    std::ofstream(path, std::ios::binary) << content;
    return path;
}

std::string target_of(const std::string &name = "wubi86") {
    return kWork + "/" + name + ".msd";
}

CodeTableImport import(const std::string &content, const std::string &target = target_of()) {
    return import_code_table(write_source(content), target);
}

std::string words(const std::string &target, const std::string &code) {
    PackedDictionary table;
    if (table.open(target) != msime::resources::OpenResult::kOk) return "unopened";
    std::string out;
    for (const auto &entry : table.lookup(code, 100)) out += (out.empty() ? "" : " ") + entry.text;
    return out;
}

std::string bytes_of(const std::string &path) {
    std::ifstream in(path, std::ios::binary);
    std::ostringstream out;
    out << in.rdbuf();
    return out.str();
}

void word_then_code_with_frequencies() {
    const CodeTableImport done = import("跑车\tkhlg\t5\n中国\tkhlg\t900\n跨国\tkhlg\t50\n你\twq\t1\n");
    CHECK(done.problem == TableProblem::kNone);
    CHECK(done.entries == 4);
    CHECK(done.skipped == 0);
    CHECK(words(target_of(), "khlg") == "中国 跨国 跑车");
    CHECK(words(target_of(), "wq") == "你");
}

void code_then_word_keeps_the_order_of_the_file() {
    const CodeTableImport done = import("khlg\t跑车\nkhlg\t中国\nwq\t你\n");
    CHECK(done.entries == 3);
    CHECK(words(target_of(), "khlg") == "跑车 中国");
}

void code_then_several_words() {
    const CodeTableImport done = import("a 工 戈\nwq 你 100\nkhlg 中国 跨国 跑车\n");
    CHECK(done.problem == TableProblem::kNone);
    CHECK(done.entries == 6);
    CHECK(words(target_of(), "a") == "工 戈");
    CHECK(words(target_of(), "wq") == "你");
    CHECK(words(target_of(), "khlg") == "中国 跨国 跑车");
}

void a_dict_yaml_header_is_not_data() {
    const CodeTableImport done = import(
        "\xEF\xBB\xBF# table\r\n---\r\nname: wubi\r\nversion: \"1\"\r\ncolumns:\r\n  - text\r\n  - code\r\n...\r\n"
        "\r\n# words\r\n工\tA\t99\tab\r\n戈\ta\t100\r\n");
    CHECK(done.problem == TableProblem::kNone);
    CHECK(done.entries == 2);
    CHECK(done.skipped == 0);
    CHECK(words(target_of(), "a") == "戈 工");
}

void lines_that_are_not_entries_are_counted() {
    const CodeTableImport done = import("工\ta\n戈\ttoolong\n单独一个词\n你\twq\n好\tvb\n工\ta\n");
    CHECK(done.problem == TableProblem::kNone);
    CHECK(done.entries == 3);
    CHECK(done.skipped == 3);
    CHECK((done.bad_lines == std::vector<size_t>{2, 3}));
}

void a_word_in_english_follows_the_layout_of_the_file() {
    const CodeTableImport done = import("工\ta\n戈\tag\nIT\titit\n");
    CHECK(done.entries == 3);
    CHECK(words(target_of(), "itit") == "IT");
}

void refused_files_leave_the_old_table() {
    CHECK(import("工\ta\n").problem == TableProblem::kNone);
    const std::string before = bytes_of(target_of());
    CHECK(import("").problem == TableProblem::kNoEntries);
    CHECK(import("# only a comment\n\n").problem == TableProblem::kNoEntries);
    CHECK(import("just a sentence without codes\n另一句话\n").problem == TableProblem::kNotACodeTable);
    CHECK(import("工\ta\n啊\tazhong\n中\tzhongg\n国\tguooo\n").problem == TableProblem::kNotACodeTable);
    CHECK(import("\xFF\xFE"
                 "a\0b\0",
                 target_of())
              .problem == TableProblem::kNotUtf8);
    CHECK(import("工\ta\n\xB9\xA4\ta\n").problem == TableProblem::kNotUtf8);
    CHECK(import_code_table(kWork + "/absent.txt", target_of()).problem == TableProblem::kUnreadable);
    CodeTableLimits small;
    small.bytes = 8;
    CHECK(import_code_table(write_source("工\ta\n戈\ta\n"), target_of(), small).problem == TableProblem::kTooLarge);
    CodeTableLimits few;
    few.entries = 1;
    CHECK(import_code_table(write_source("工\ta\n戈\ta\n"), target_of(), few).problem == TableProblem::kTooLarge);
    CHECK(bytes_of(target_of()) == before);
    CHECK(import("工\ta\n", kWork + "/no/such/folder/wubi86.msd").problem == TableProblem::kWriteFailed);
    size_t files = 0;
    for (const auto &item : fs::directory_iterator(kWork)) files += item.path().extension() == ".tmp" ? 1 : 0;
    CHECK(files == 0);
}

void a_half_written_file_of_an_interrupted_import_is_replaced() {
    std::ofstream(target_of() + ".tmp", std::ios::binary) << "half";
    CHECK(import("戈\ta\n").problem == TableProblem::kNone);
    CHECK(words(target_of(), "a") == "戈");
    CHECK(!fs::exists(target_of() + ".tmp"));
}

void a_table_of_the_size_of_a_full_wubi_table() {
    std::string content;
    content.reserve(20u << 20);
    for (int i = 0; i < 800000; ++i) {
        std::string code;
        for (int value = i % 390625, k = 0; k < 4; ++k, value /= 25)
            code.push_back(static_cast<char>('a' + value % 25));
        content += "词" + std::to_string(i) + "\t" + code + "\t" + std::to_string(i) + "\n";
    }
    const CodeTableImport done = import(content);
    CHECK(done.problem == TableProblem::kNone);
    CHECK(done.entries == 800000);
    CHECK(words(target_of(), "aaaa") == "词781250 词390625 词0");
}

void a_word_the_user_added_stays_first_on_an_imported_table(int argc, char **argv) {
    Fixture fixture(argc, argv, "code_table_import");
    msime_set_scheme(fixture.s, 3);
    const std::string table = target_of("wubixsj");
    CHECK(import("甲\twftc\n乙\twftc\n", table).problem == TableProblem::kNone);
    CHECK(msime_load_wubi_dict(fixture.s, table.c_str()) == 1);
    CHECK(msime_wubi_add_word(fixture.s, "wftc", "自造词") == 1);
    CHECK(import("什么\twftc\t9000000\n甚么\twftc\t800\n", table).problem == TableProblem::kNone);
    CHECK(msime_load_wubi_dict(fixture.s, table.c_str()) == 1);
    msime_clear(fixture.s);
    type_letters(fixture.s, "wft");
    msime_input_letter(fixture.s, 'c');
    CHECK(join_candidates(fixture.s, 3) == "自造词 | 什么 | 甚么");
}

} // namespace

int main(int argc, char **argv) {
    fs::remove_all(kWork);
    fs::create_directories(kWork);
    word_then_code_with_frequencies();
    code_then_word_keeps_the_order_of_the_file();
    code_then_several_words();
    a_dict_yaml_header_is_not_data();
    lines_that_are_not_entries_are_counted();
    a_word_in_english_follows_the_layout_of_the_file();
    refused_files_leave_the_old_table();
    a_half_written_file_of_an_interrupted_import_is_replaced();
    a_table_of_the_size_of_a_full_wubi_table();
    a_word_the_user_added_stays_first_on_an_imported_table(argc, argv);
    fs::remove_all(kWork);
    return report();
}
