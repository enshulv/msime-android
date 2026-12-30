#pragma once

#include "capi/handle.h"
#include "msd_writer.h"
#include "support.h"

#include "lm/model.hh"

#include <chrono>
#include <cstdint>
#include <cstdio>
#include <fstream>
#include <string>
#include <utility>
#include <vector>

inline std::chrono::steady_clock::time_point stopped_clock() {
    return {};
}

inline void stop_sentence_clock(MsimeSession *s) {
    s->session.set_sentence_clock(&stopped_clock);
}

struct DictionaryEntry {
    std::string key;
    std::string value;
    int32_t weight;
};

inline void write_dictionary(const std::string &path, const std::vector<DictionaryEntry> &entries) {
    std::vector<msd_writer::Record> records;
    for (const auto &entry : entries) {
        std::string initials;
        for (size_t i = 0; i < entry.key.size(); ++i) {
            if (i == 0 || entry.key[i - 1] == '\'') initials.push_back(entry.key[i]);
        }
        records.push_back({entry.key, entry.value, entry.weight, std::move(initials)});
    }
    CHECK(msd_writer::write(path, std::move(records)));
}

struct ModelWords {
    std::vector<std::pair<std::string, double>> unigrams;
    std::vector<std::pair<std::string, double>> bigrams;
    std::vector<std::pair<std::string, double>> trigrams = {};
};

inline void write_arpa(const std::string &path, const ModelWords &words) {
    std::ofstream out(path, std::ios::binary);
    out << "\\data\\\nngram 1=" << words.unigrams.size() + 3 << "\nngram 2=" << words.bigrams.size() + 1;
    if (!words.trigrams.empty()) out << "\nngram 3=" << words.trigrams.size();
    out << "\n\n\\1-grams:\n-5.0\t<unk>\n-99\t<s>\t0.0\n-1.0\t</s>\n";
    for (const auto &word : words.unigrams) out << word.second << "\t" << word.first << "\t0.0\n";
    out << "\n\\2-grams:\n-1.0\t<s> </s>\n";
    for (const auto &pair : words.bigrams) out << pair.second << "\t" << pair.first << "\n";
    if (!words.trigrams.empty()) out << "\n\\3-grams:\n";
    for (const auto &triple : words.trigrams) out << triple.second << "\t" << triple.first << "\n";
    out << "\n\\end\\\n";
}

inline std::string build_model(const std::string &name, const ModelWords &words) {
    const std::string arpa = name + ".arpa";
    const std::string binary = name + ".lm";
    write_arpa(arpa, words);
    std::remove(binary.c_str());
    lm::ngram::Config config;
    config.show_progress = false;
    config.messages = nullptr;
    config.write_mmap = binary.c_str();
    lm::ngram::QuantTrieModel model(arpa.c_str(), config);
    std::remove(arpa.c_str());
    return binary;
}
