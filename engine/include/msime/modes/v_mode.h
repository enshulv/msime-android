#pragma once

#include "msime/types/local.h"

#include <cstdint>
#include <string>
#include <vector>

namespace msime {

// ---------- Number conversion ----------

// "123" -> "一百二十三"; supports 0..99999999.
std::string chinese_number(int64_t value);
// Financial uppercase: "123" -> "壹佰贰拾叁".
std::string financial_number(int64_t value);

// ---------- V mode (calculation) ----------

// Evaluates an arithmetic expression ("1+2*3", "(4+5)/3", "2^10", "10%3").
// Returns false when the expression is invalid or incomplete.
bool evaluate_expression(const std::string &expr, double *result, std::string *formatted);

// ---------- V mode entry ----------

// Runs the "v" prefix: calculation, or number conversion ("v123" -> 一百二十三,
// "v123.45" -> 一二三点四五 / 123.45). Returns empty when not applicable.
std::vector<LocalCandidate> query_v_mode(const std::string &input_after_v);

} // namespace msime
