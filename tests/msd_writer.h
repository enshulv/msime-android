#pragma once

#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <map>
#include <set>
#include <string>
#include <vector>

namespace msd_writer {

struct Record {
    std::string code;
    std::string text;
    int64_t weight;
    std::string alias;
};

inline constexpr size_t kBlockKeys = 16;
inline constexpr size_t kBlockTexts = 16;
inline constexpr size_t kFanout = 64;

inline void put(std::string &out, uint64_t value, int bytes) {
    for (int i = 0; i < bytes; ++i) out.push_back(static_cast<char>((value >> (8 * i)) & 0xff));
}

inline void varint(std::string &out, size_t value) {
    while (value >= 0x80) {
        out.push_back(static_cast<char>((value & 0x7f) | 0x80));
        value >>= 7;
    }
    out.push_back(static_cast<char>(value));
}

inline size_t shared_prefix(const std::string &a, const std::string &b) {
    size_t n = 0;
    while (n < a.size() && n < b.size() && a[n] == b[n]) ++n;
    return n;
}

inline void front_coded(std::string &data, std::string &previous, const std::string &item) {
    const size_t shared = shared_prefix(previous, item);
    varint(data, shared);
    varint(data, item.size() - shared);
    data += item.substr(shared);
    previous = item;
}

inline void key_index(const std::vector<std::pair<std::string, uint32_t>> &keys, std::string &blocks,
                      std::string &data) {
    std::string previous;
    uint32_t first = 0;
    for (size_t i = 0; i < keys.size(); ++i) {
        if (i % kBlockKeys == 0) {
            put(blocks, data.size(), 4);
            put(blocks, first, 4);
            previous.clear();
        }
        front_coded(data, previous, keys[i].first);
        varint(data, keys[i].second);
        first += keys[i].second;
    }
    put(blocks, data.size(), 4);
    put(blocks, first, 4);
}

inline uint32_t crc32(const std::string &bytes) {
    uint32_t crc = 0xffffffffu;
    for (unsigned char byte : bytes) {
        crc ^= byte;
        for (int i = 0; i < 8; ++i) crc = (crc >> 1) ^ (0xedb88320u & (0u - (crc & 1u)));
    }
    return crc ^ 0xffffffffu;
}

inline bool write(const std::string &path, std::vector<Record> records) {
    std::sort(records.begin(), records.end(), [](const Record &a, const Record &b) {
        if (a.code != b.code) return a.code < b.code;
        if (a.weight != b.weight) return a.weight > b.weight;
        return a.text < b.text;
    });

    std::set<std::string> text_set;
    std::set<int64_t> weight_set;
    for (const auto &record : records) {
        text_set.insert(record.text);
        weight_set.insert(record.weight);
    }
    const std::vector<std::string> texts(text_set.begin(), text_set.end());
    const std::vector<int64_t> weights(weight_set.begin(), weight_set.end());
    std::map<std::string, uint32_t> text_ids;
    for (size_t i = 0; i < texts.size(); ++i) text_ids[texts[i]] = static_cast<uint32_t>(i);
    std::map<int64_t, uint32_t> weight_ids;
    for (size_t i = 0; i < weights.size(); ++i) weight_ids[weights[i]] = static_cast<uint32_t>(i);

    std::string entries;
    std::vector<std::pair<std::string, uint32_t>> keys;
    std::vector<uint32_t> maximums;
    for (const auto &record : records) {
        if (keys.empty() || keys.back().first != record.code) {
            keys.emplace_back(record.code, 0);
            if ((keys.size() - 1) % kBlockKeys == 0) maximums.push_back(0);
        }
        ++keys.back().second;
        maximums.back() = std::max(maximums.back(), weight_ids[record.weight]);
        put(entries, text_ids[record.text], 3);
        put(entries, weight_ids[record.weight], 2);
    }

    std::string weight_bytes, key_blocks, key_data, key_max, text_blocks, text_data, reverse;
    for (int64_t weight : weights) put(weight_bytes, static_cast<uint64_t>(weight), 8);
    key_index(keys, key_blocks, key_data);
    for (uint32_t value : maximums) put(key_max, value, 4);
    for (std::vector<uint32_t> level = maximums; level.size() > kFanout;) {
        std::vector<uint32_t> next;
        for (size_t i = 0; i < level.size(); i += kFanout) {
            next.push_back(*std::max_element(level.begin() + i, level.begin() + std::min(i + kFanout, level.size())));
        }
        for (uint32_t value : next) put(key_max, value, 4);
        level = next;
    }
    std::string previous;
    for (size_t i = 0; i < texts.size(); ++i) {
        if (i % kBlockTexts == 0) {
            put(text_blocks, text_data.size(), 4);
            previous.clear();
        }
        front_coded(text_data, previous, texts[i]);
    }
    put(text_blocks, text_data.size(), 4);
    std::vector<uint32_t> order(records.size());
    for (size_t i = 0; i < order.size(); ++i) order[i] = static_cast<uint32_t>(i);
    std::stable_sort(order.begin(), order.end(),
                     [&](uint32_t a, uint32_t b) { return text_ids[records[a].text] < text_ids[records[b].text]; });
    for (uint32_t index : order) put(reverse, index, 3);

    std::vector<std::pair<uint32_t, std::string>> sections = {{1, weight_bytes}, {2, entries}, {3, key_blocks},
                                                              {4, key_data},     {5, key_max}, {6, text_blocks},
                                                              {7, text_data},    {8, reverse}};

    std::vector<uint32_t> aliased;
    for (size_t i = 0; i < records.size(); ++i) {
        if (!records[i].alias.empty()) aliased.push_back(static_cast<uint32_t>(i));
    }
    std::sort(aliased.begin(), aliased.end(), [&](uint32_t a, uint32_t b) {
        if (records[a].alias != records[b].alias) return records[a].alias < records[b].alias;
        if (records[a].weight != records[b].weight) return records[a].weight > records[b].weight;
        if (records[a].text != records[b].text) return records[a].text < records[b].text;
        return a < b;
    });
    std::vector<std::pair<std::string, uint32_t>> alias_keys;
    std::string alias_blocks, alias_data, postings;
    for (uint32_t index : aliased) {
        if (alias_keys.empty() || alias_keys.back().first != records[index].alias) {
            alias_keys.emplace_back(records[index].alias, 0);
        }
        ++alias_keys.back().second;
        put(postings, index, 3);
    }
    if (!aliased.empty()) {
        key_index(alias_keys, alias_blocks, alias_data);
        sections.insert(sections.end(), {{9, alias_blocks}, {10, alias_data}, {11, postings}});
    }

    constexpr size_t kHeader = 56;
    constexpr size_t kSection = 24;
    size_t offset = kHeader + kSection * sections.size();
    std::string table, body;
    for (const auto &section : sections) {
        const size_t padding = (8 - offset % 8) % 8;
        body.append(padding, '\0');
        offset += padding;
        put(table, section.first, 4);
        put(table, 0, 4);
        put(table, offset, 8);
        put(table, section.second.size(), 8);
        body += section.second;
        offset += section.second.size();
    }

    const auto header = [&](uint32_t crc) {
        std::string out("MSDICT\0\0", 8);
        put(out, 1, 4);
        put(out, aliased.empty() ? 0 : 4, 4);
        put(out, records.size(), 4);
        put(out, keys.size(), 4);
        put(out, texts.size(), 4);
        put(out, alias_keys.size(), 4);
        put(out, 2, 1);
        put(out, 3, 1);
        put(out, kBlockKeys, 1);
        put(out, 0, 1);
        put(out, weights.size(), 4);
        put(out, offset, 8);
        put(out, sections.size(), 4);
        put(out, crc, 4);
        return out;
    };
    const std::string file = header(crc32(header(0) + table + body)) + table + body;

    std::FILE *target = std::fopen(path.c_str(), "wb");
    if (!target) return false;
    const bool written = std::fwrite(file.data(), 1, file.size(), target) == file.size();
    return std::fclose(target) == 0 && written;
}

} // namespace msd_writer
