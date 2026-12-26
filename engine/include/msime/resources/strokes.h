#pragma once

#include <string>

namespace msime {

bool load_strokes(const std::string &path);
bool strokes_loaded();
bool is_stroke_prefix(const std::string &strokes);
bool starts_with_strokes(const std::string &text, const std::string &prefix);

} // namespace msime
