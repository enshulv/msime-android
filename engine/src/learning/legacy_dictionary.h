#pragma once

#include "msime/learning/records.h"
#include "msime/learning/user_data.h"
#include "msime/learning/user_state.h"
#include "msime/learning/user_store.h"

#include <optional>
#include <string_view>
#include <vector>

namespace msime {
namespace learning {

struct LegacyWords {
    std::vector<Record> records;
    int unimported_lines = 0;
};

enum class PinOrder { DictionaryWeight, Count };

LegacyWords read_legacy_words(std::string_view content, const UserState &state, const LegacyCatalog &catalog,
                              PinOrder pins = PinOrder::DictionaryWeight);

std::vector<Record> recover_legacy_words(std::string_view content, const UserState &state,
                                         const LegacyCatalog &catalog);

bool complete(const LegacyCatalog &catalog);

bool upgrade_counted_words(UserState &state, const OlderWords &older, const LegacyCatalog &catalog);

} // namespace learning
} // namespace msime
