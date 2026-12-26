#pragma once

#include "learning/transfer.h"
#include "msime/learning/quick_phrases.h"
#include "msime/learning/user_dictionary.h"

#include <cstddef>
#include <cstdint>
#include <functional>
#include <optional>
#include <string>
#include <vector>

namespace msime {
namespace learning {

struct BuiltinEntry {
    std::string key;
    std::string text;
    int32_t weight = 0;
};

struct Builtin {
    std::function<void(DictionaryKind, const std::string &prefix, const std::function<void(const BuiltinEntry &)> &)>
        each_with_prefix;
    std::function<std::vector<BuiltinEntry>(DictionaryKind, const std::string &key)> at_key;
};

struct WordRow {
    DictionaryKind kind = DictionaryKind::Pinyin;
    std::string key;
    std::string text;
    int64_t weight = 0;
};

struct WordPage {
    EntryError rejection = EntryError::None;
    size_t total = 0;
    std::vector<WordRow> rows;
};

WordPage browse_words(const UserDictionary &user, const Builtin &builtin, DictionaryKind kind, const std::string &query,
                      size_t offset, size_t limit);

struct WordDraft {
    std::string key;
    std::string text;
    std::optional<int64_t> weight;
};

EntryError add_entry(UserDictionary &user, const Builtin &builtin, DictionaryKind kind, const WordDraft &draft,
                     int64_t now);
EntryError edit_entry(UserDictionary &user, const Builtin &builtin, const EntryId &old, const WordDraft &draft,
                      int64_t now);
EntryError delete_entry(UserDictionary &user, const EntryId &id, int64_t now);

struct ImportOutcome {
    bool written = true;
    size_t imported = 0;
    size_t skipped = 0;
};

ImportOutcome import_entries(UserDictionary &user, const Builtin &builtin, DictionaryKind kind,
                             const std::vector<WordDraft> &drafts, int64_t now);

struct PhrasePage {
    EntryError rejection = EntryError::None;
    size_t total = 0;
    std::vector<QuickPhrase> rows;
};

struct PhraseKey {
    std::string code;
    std::string text;
};

PhrasePage browse_phrases(const QuickPhrases &phrases, const std::string &query, bool whole_code, size_t offset,
                          size_t limit);
EntryError save_phrase(QuickPhrases &phrases, const std::optional<PhraseKey> &old, const QuickPhrase &draft,
                       int64_t now);
EntryError delete_phrase(QuickPhrases &phrases, const PhraseKey &key, int64_t now);
ImportOutcome import_phrases(QuickPhrases &phrases, const std::vector<QuickPhrase> &drafts, int64_t now);

std::vector<WordRow> exported_words(const UserDictionary &user, const Builtin &builtin, DictionaryKind kind);

} // namespace learning
} // namespace msime
