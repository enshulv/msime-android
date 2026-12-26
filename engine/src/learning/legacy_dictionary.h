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
    bool has_unimported_lines = false;
};

LegacyWords read_legacy_words(std::string_view content, const UserState &state, const LegacyCatalog &catalog);

bool complete(const LegacyCatalog &catalog);

UserStore::Upgraded upgrade_counted_words(const UserState &older, std::vector<Record> &since,
                                          const LegacyCatalog &catalog);

} // namespace learning
} // namespace msime
