/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
#include "msime/capi/code_table.h"

#include "msime/resources/code_table_import.h"

#include <exception>
#include <string>

extern "C" {

const char *msime_import_code_table(const char *source, const char *target) {
    using msime::resources::TableProblem;
    thread_local std::string report;
    msime::resources::CodeTableImport done;
    done.problem = TableProblem::kUnreadable;
    if (source && target) {
        try {
            done = msime::resources::import_code_table(source, target);
        } catch (const std::exception &) {
            done = {};
            done.problem = TableProblem::kTooLarge;
        }
    }
    report = std::to_string(static_cast<int>(done.problem)) + '\n' + std::to_string(done.entries) + '\n' +
             std::to_string(done.skipped) + '\n';
    for (size_t i = 0; i < done.bad_lines.size(); ++i) {
        if (i > 0) report += ',';
        report += std::to_string(done.bad_lines[i]);
    }
    return report.c_str();
}

} // extern "C"
