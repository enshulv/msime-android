/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
#pragma once

#include <cstddef>
#include <string>
#include <vector>

namespace msime::resources {

enum class TableProblem {
    kNone = 0,
    kUnreadable = 1,
    kNotUtf8 = 2,
    kTooLarge = 3,
    kNoEntries = 4,
    kNotACodeTable = 5,
    kWriteFailed = 6,
};

struct CodeTableImport {
    TableProblem problem = TableProblem::kNone;
    size_t entries = 0;
    size_t skipped = 0;
    std::vector<size_t> bad_lines;
};

struct CodeTableLimits {
    size_t bytes = size_t{64} << 20;
    size_t entries = 2000000;
};

CodeTableImport import_code_table(const std::string &source, const std::string &target,
                                  const CodeTableLimits &limits = {});

} // namespace msime::resources
