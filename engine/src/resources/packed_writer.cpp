/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
#include "resources/packed_writer.h"

#include "msime/resources/packed_dictionary.h"

#include <algorithm>
#include <array>
#include <cstdio>
#include <numeric>

#include <unistd.h>

namespace msime::resources {

namespace {

constexpr size_t kBlockKeys = 16;
constexpr size_t kBlockTexts = 16;
constexpr size_t kFanout = 64;
constexpr size_t kHeaderSize = 56;
constexpr size_t kSectionSize = 24;
constexpr size_t kIdWidth = 3;
constexpr size_t kMostIds = size_t{1} << 24;

void put(std::string &out, uint64_t value, size_t bytes) {
    for (size_t i = 0; i < bytes; ++i) out.push_back(static_cast<char>((value >> (8 * i)) & 0xff));
}

void varint(std::string &out, size_t value) {
    while (value >= 0x80) {
        out.push_back(static_cast<char>((value & 0x7f) | 0x80));
        value >>= 7;
    }
    out.push_back(static_cast<char>(value));
}

void front_coded(std::string &data, std::string_view &previous, std::string_view item) {
    size_t shared = 0;
    while (shared < previous.size() && shared < item.size() && previous[shared] == item[shared]) ++shared;
    varint(data, shared);
    varint(data, item.size() - shared);
    data.append(item.substr(shared));
    previous = item;
}

uint32_t crc32(uint32_t crc, std::string_view bytes) {
    static const std::array<uint32_t, 256> table = [] {
        std::array<uint32_t, 256> built{};
        for (uint32_t i = 0; i < 256; ++i) {
            uint32_t value = i;
            for (int bit = 0; bit < 8; ++bit) value = (value >> 1) ^ ((value & 1) ? 0xEDB88320u : 0u);
            built[i] = value;
        }
        return built;
    }();
    crc = ~crc;
    for (const char byte : bytes) crc = (crc >> 8) ^ table[(crc ^ static_cast<unsigned char>(byte)) & 0xFF];
    return ~crc;
}

struct Image {
    std::array<std::string, 8> sections;
    size_t keys = 0;
    size_t texts = 0;
    size_t weights = 0;
    size_t weight_width = 2;
};

Image image_of(const std::vector<PackedRow> &rows) {
    Image image;
    auto &[weights, entries, key_blocks, key_data, key_max, text_blocks, text_data, reverse] = image.sections;

    std::vector<uint32_t> distinct;
    distinct.reserve(rows.size());
    for (const auto &row : rows) distinct.push_back(row.weight);
    std::sort(distinct.begin(), distinct.end());
    distinct.erase(std::unique(distinct.begin(), distinct.end()), distinct.end());
    image.weights = distinct.size();
    image.weight_width = distinct.size() > 0xFFFF ? 4 : 2;
    for (const uint32_t weight : distinct) put(weights, weight, 8);

    std::vector<uint32_t> by_text(rows.size());
    std::iota(by_text.begin(), by_text.end(), 0u);
    std::stable_sort(by_text.begin(), by_text.end(),
                     [&](uint32_t a, uint32_t b) { return rows[a].text < rows[b].text; });
    std::vector<uint32_t> text_ids(rows.size());
    std::string_view previous;
    std::string_view last;
    for (const uint32_t index : by_text) {
        const std::string_view text = rows[index].text;
        if (image.texts == 0 || text != last) {
            if (image.texts % kBlockTexts == 0) {
                put(text_blocks, text_data.size(), 4);
                previous = {};
            }
            front_coded(text_data, previous, text);
            last = text;
            ++image.texts;
        }
        text_ids[index] = static_cast<uint32_t>(image.texts - 1);
        put(reverse, index, kIdWidth);
    }
    put(text_blocks, text_data.size(), 4);

    std::vector<uint32_t> maximums;
    std::string_view previous_code;
    for (size_t first = 0; first < rows.size();) {
        const std::string_view code = rows[first].code;
        if (image.keys % kBlockKeys == 0) {
            put(key_blocks, key_data.size(), 4);
            put(key_blocks, first, 4);
            previous_code = {};
            maximums.push_back(0);
        }
        size_t next = first;
        for (; next < rows.size() && rows[next].code == code; ++next) {
            const auto weight_id = static_cast<uint32_t>(
                std::lower_bound(distinct.begin(), distinct.end(), rows[next].weight) - distinct.begin());
            maximums.back() = std::max(maximums.back(), weight_id);
            put(entries, text_ids[next], kIdWidth);
            put(entries, weight_id, image.weight_width);
        }
        front_coded(key_data, previous_code, code);
        varint(key_data, next - first);
        ++image.keys;
        first = next;
    }
    put(key_blocks, key_data.size(), 4);
    put(key_blocks, rows.size(), 4);

    for (const uint32_t value : maximums) put(key_max, value, 4);
    for (std::vector<uint32_t> level = maximums; level.size() > kFanout;) {
        std::vector<uint32_t> next;
        for (size_t i = 0; i < level.size(); i += kFanout) {
            next.push_back(
                *std::max_element(level.begin() + static_cast<std::ptrdiff_t>(i),
                                  level.begin() + static_cast<std::ptrdiff_t>(std::min(i + kFanout, level.size()))));
        }
        for (const uint32_t value : next) put(key_max, value, 4);
        level = next;
    }
    return image;
}

bool write_file(const std::string &path, const std::vector<PackedRow> &rows) {
    const Image image = image_of(rows);
    std::string table;
    size_t offset = kHeaderSize + kSectionSize * image.sections.size();
    std::array<size_t, 8> padding{};
    for (size_t i = 0; i < image.sections.size(); ++i) {
        padding[i] = (8 - offset % 8) % 8;
        offset += padding[i];
        put(table, i + 1, 4);
        put(table, 0, 4);
        put(table, offset, 8);
        put(table, image.sections[i].size(), 8);
        offset += image.sections[i].size();
    }

    const auto header = [&](uint32_t crc) {
        std::string out("MSDICT\0\0", 8);
        put(out, 1, 4);
        put(out, 0, 4);
        put(out, rows.size(), 4);
        put(out, image.keys, 4);
        put(out, image.texts, 4);
        put(out, 0, 4);
        put(out, image.weight_width, 1);
        put(out, kIdWidth, 1);
        put(out, kBlockKeys, 1);
        put(out, 0, 1);
        put(out, image.weights, 4);
        put(out, offset, 8);
        put(out, image.sections.size(), 4);
        put(out, crc, 4);
        return out;
    };
    const std::string zeros(8, '\0');
    uint32_t crc = crc32(crc32(0, header(0)), table);
    for (size_t i = 0; i < image.sections.size(); ++i) {
        crc = crc32(crc32(crc, std::string_view(zeros).substr(0, padding[i])), image.sections[i]);
    }

    std::FILE *file = std::fopen(path.c_str(), "wb");
    if (!file) return false;
    const auto emit = [file](std::string_view bytes) {
        return std::fwrite(bytes.data(), 1, bytes.size(), file) == bytes.size();
    };
    bool written = emit(header(crc)) && emit(table);
    for (size_t i = 0; written && i < image.sections.size(); ++i) {
        written = emit(std::string_view(zeros).substr(0, padding[i])) && emit(image.sections[i]);
    }
    written = written && std::fflush(file) == 0 && fsync(fileno(file)) == 0;
    return std::fclose(file) == 0 && written;
}

} // namespace

bool write_packed(const std::string &target, const std::vector<PackedRow> &rows) {
    if (rows.empty() || rows.size() >= kMostIds) return false;
    const std::string pending = target + ".tmp";
    PackedDictionary check;
    const bool ready = write_file(pending, rows) && check.open(pending) == OpenResult::kOk;
    check.close();
    if (ready && std::rename(pending.c_str(), target.c_str()) == 0) return true;
    std::remove(pending.c_str());
    return false;
}

} // namespace msime::resources
