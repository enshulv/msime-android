/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
#pragma once

#include <cstdint>
#include <string>
#include <string_view>
#include <vector>

namespace msime::resources {

struct PackedRow {
    std::string_view code;
    std::string_view text;
    uint32_t weight;
};

bool write_packed(const std::string &target, const std::vector<PackedRow> &rows);

} // namespace msime::resources
