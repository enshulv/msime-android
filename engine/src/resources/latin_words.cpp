#include "msime/resources/latin_words.h"

#include "msime/resources/packed_dictionary.h"
#include "msime/syllables.h"

#include <utility>

namespace msime {

namespace {

constexpr uint8_t kWholeOnly = 1;

} // namespace

std::vector<LatinWord> &latin_words() {
    static std::vector<LatinWord> words;
    return words;
}

void load_latin_words(const std::string &path) {
    std::vector<LatinWord> &words = latin_words();
    if (!words.empty()) return;
    resources::PackedDictionary table;
    if (table.open(path) != resources::OpenResult::kOk) return;
    for (auto &entry : table.lookup_prefix("", table.size())) {
        words.push_back({std::move(entry.text), split_key(entry.note), (entry.flags & kWholeOnly) != 0, entry.weight});
    }
}

} // namespace msime
