#pragma once

#include "msime/resources/japanese_dictionary.h"
#include "msime/types/japanese.h"

namespace msime {

JapaneseMatches match_japanese(const JapaneseDictionary &dictionary, const JapaneseReading &reading);

} // namespace msime
