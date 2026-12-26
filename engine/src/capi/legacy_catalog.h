#pragma once

#include "msime/learning/user_data.h"
#include "msime/resources/dictionary.h"

#include <string>

namespace msime {

// Reads the dictionaries next to the pinyin dictionary only when the importer asks for them.
learning::LegacyCatalog legacy_catalog(const Dictionary &pinyin, const std::string &dictionary_directory);

} // namespace msime
