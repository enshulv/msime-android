#pragma once

#include "composition/composition.h"
#include "msime/options.h"
#include "msime/types/japanese.h"

#include <optional>
#include <string>

namespace msime {

std::optional<size_t> japanese_prefix(const SessionOptions &options, const CompositionView &composition);
bool kana_direct(const SessionOptions &options);
std::string literal_of(const SessionOptions &options, const Composition &composition);
bool temporary_chinese(const SessionOptions &options, const CompositionView &composition);
std::optional<size_t> japanese_hold(const SessionOptions &options, const CompositionView &composition);
CompositionEdit japanese_edit(const SessionOptions &options, const CompositionView &composition);
JapaneseReading japanese_reading(const SessionOptions &options, const CompositionView &composition, size_t prefix);
std::string japanese_preedit(const SessionOptions &options, const CompositionView &composition, size_t prefix,
                             JapanesePreeditStyle style);
size_t japanese_caret(const SessionOptions &options, const CompositionView &composition, size_t prefix,
                      JapanesePreeditStyle style);

} // namespace msime
