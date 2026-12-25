#pragma once

#include "msime/numerals.h"
#include "msime/types/local.h"

#include <string>
#include <vector>

namespace msime {

bool evaluate_expression(const std::string &expr, double *result, std::string *formatted);

std::vector<LocalCandidate> query_v_mode(const std::string &input_after_v);

} // namespace msime
