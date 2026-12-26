#include "msime/resources/english_phrases.h"

#include "msime/utf8.h"

#include <utility>

namespace msime {

namespace {

constexpr size_t kEverySpelling = static_cast<size_t>(-1);

std::string letters_of(std::string_view phrase) {
    std::string letters;
    for (char ch : phrase) {
        if (is_ascii_letter(ch)) letters.push_back(ch);
    }
    return to_lower_ascii(letters);
}

} // namespace

bool EnglishPhrases::load(const std::string &path) {
    return table_.open(path, resources::Integrity::kAssumeVerified) == resources::OpenResult::kOk;
}

std::vector<EnglishPhrase> EnglishPhrases::matching(std::string_view letters, size_t limit) const {
    std::vector<EnglishPhrase> out;
    if (letters.empty()) return out;
    for (auto &entry : table_.lookup(letters, limit)) out.push_back({std::move(entry.text), std::move(entry.code)});
    const auto longer = [&](std::string_view code) { return code != letters; };
    for (auto &entry : table_.lookup_prefix(letters, limit, longer))
        out.push_back({std::move(entry.text), std::move(entry.code)});
    return out;
}

std::string EnglishPhrases::gloss(std::string_view phrase) const {
    const std::string wanted = to_lower_ascii(std::string(phrase));
    for (auto &entry : table_.lookup(letters_of(phrase), kEverySpelling)) {
        if (to_lower_ascii(entry.text) == wanted) return std::move(entry.note);
    }
    return {};
}

} // namespace msime
