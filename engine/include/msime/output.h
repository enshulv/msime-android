#pragma once

#include <string>
#include <string_view>

namespace msime {

// Full-width <-> half-width conversion for ASCII letters, digits, and punctuation.
std::string to_fullwidth(std::string_view text);
std::string to_halfwidth(std::string_view text);

// Simple Simplified <-> Traditional conversion for a handful of very common
// characters used by the UI toggle. (The full table is a build-time asset in
// the Windows product; this keeps the toggle functional without a 30k table.)
std::string to_traditional(std::string_view text);
std::string to_simplified(std::string_view text);

} // namespace msime
