#include "msime/output.h"

#include "msime/utf8.h"

#include <algorithm>
#include <fstream>
#include <unordered_map>

namespace msime {

namespace {

struct Table {
    std::unordered_map<std::u32string, std::vector<std::u32string>> entries;
    size_t longest = 0;

    void read(const std::string &path) {
        std::ifstream file(path, std::ios::binary);
        for (std::string line; std::getline(file, line);) {
            if (!line.empty() && line.back() == '\r') line.pop_back();
            const size_t tab = line.find('\t');
            if (line.empty() || line.front() == '#' || tab == std::string::npos) continue;
            std::vector<std::u32string> values;
            for (const auto &value : split(std::string_view(line).substr(tab + 1), ' ')) {
                if (!value.empty()) values.push_back(utf8_to_utf32(value));
            }
            if (values.empty()) continue;
            std::u32string key = utf8_to_utf32(std::string_view(line).substr(0, tab));
            longest = std::max(longest, key.size());
            entries.emplace(std::move(key), std::move(values));
        }
    }

    const std::vector<std::u32string> *find(const std::u32string &key) const {
        const auto found = entries.find(key);
        return found == entries.end() ? nullptr : &found->second;
    }

    std::u32string convert(const std::u32string &text) const {
        std::u32string out;
        for (size_t at = 0; at < text.size();) {
            const std::vector<std::u32string> *values = nullptr;
            size_t size = std::min(longest, text.size() - at);
            for (; size > 0; --size) {
                values = find(text.substr(at, size));
                if (values) break;
            }
            if (values) {
                out += values->front();
                at += size;
            } else {
                out += text[at++];
            }
        }
        return out;
    }
};

Table read_tables(const std::string &directory, std::initializer_list<const char *> names) {
    Table table;
    for (const char *name : names) table.read(directory + "/" + name);
    return table;
}

} // namespace

struct Converter::Tables {
    Table compatibility;
    Table standard;
    Table characters;
    Table taiwan;
    Table hong_kong;
    Table reverse;

    const Table &variants(Region region) const { return region == Region::HongKong ? hong_kong : taiwan; }

    std::u32string to_standard(const std::u32string &simplified) const { return standard.convert(simplified); }
};

Region region_for_country(std::string_view country) {
    return country == "HK" || country == "MO" ? Region::HongKong : Region::Taiwan;
}

Converter Converter::load(const std::string &directory) {
    auto tables = std::make_shared<Tables>();
    tables->characters = read_tables(directory, {"STCharacters.txt"});
    if (tables->characters.entries.empty()) return {};
    tables->compatibility = read_tables(directory, {"CJK_Compatibility_Ideographs.txt"});
    tables->standard =
        read_tables(directory, {"STPhrases.txt", "STPhrases_GeneratedFromRegionalPhrases.txt", "STCharacters.txt"});
    tables->taiwan = read_tables(directory, {"TWVariantsPhrases.txt", "TWVariants.txt"});
    tables->hong_kong = read_tables(directory, {"HKVariantsPhrases.txt", "HKVariants.txt"});
    tables->reverse = read_tables(directory, {"TSCharacters.txt"});
    Converter converter;
    converter.tables_ = std::move(tables);
    return converter;
}

bool Converter::available() const {
    return tables_ != nullptr;
}

std::string Converter::traditional(std::string_view simplified, Region region) const {
    if (!tables_) return std::string(simplified);
    const std::u32string text = tables_->compatibility.convert(utf8_to_utf32(simplified));
    return utf32_to_utf8(tables_->variants(region).convert(tables_->to_standard(text)));
}

std::vector<std::string> Converter::writings(std::string_view simplified, Region region) const {
    if (!tables_) return {std::string(simplified)};
    const std::u32string word = tables_->compatibility.convert(utf8_to_utf32(simplified));
    const std::u32string standard = tables_->to_standard(word);
    const Region other = region == Region::HongKong ? Region::Taiwan : Region::HongKong;
    std::vector<std::u32string> found{tables_->variants(region).convert(standard),
                                      tables_->variants(other).convert(standard), standard};
    if (word.size() == 1) {
        if (const auto *values = tables_->characters.find(word)) {
            for (const auto &value : *values) {
                if (value == word || !tables_->characters.find(value)) found.push_back(value);
            }
        }
    }
    std::vector<std::string> out;
    for (const auto &writing : found) {
        std::string text = utf32_to_utf8(writing);
        if (std::find(out.begin(), out.end(), text) == out.end()) out.push_back(std::move(text));
    }
    return out;
}

std::string Converter::simplified(std::string_view traditional) const {
    if (!tables_) return std::string(traditional);
    return utf32_to_utf8(tables_->reverse.convert(tables_->compatibility.convert(utf8_to_utf32(traditional))));
}

} // namespace msime
