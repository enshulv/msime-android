#pragma once

#include "msime/types/dictionary_kind.h"

#include <cstdint>
#include <optional>
#include <string>
#include <variant>

namespace msime {
namespace learning {

using msime::DictionaryKind;

inline constexpr int64_t kWeightUnit = 1000000;

struct EntryId {
    DictionaryKind kind = DictionaryKind::Pinyin;
    std::string key;
    std::string text;
};

struct Context {
    DictionaryKind kind = DictionaryKind::Pinyin;
    std::string input;
};

enum class Origin { Learned, Added, Edited, Temporary };

enum class SourceStatus { On, Off, Deleted };

struct EntryRecord {
    EntryId id;
    int64_t weight = 0;
    int64_t dictionary_weight = 0;
    Origin origin = Origin::Added;
    int64_t time = 0;
    std::optional<int64_t> unpinned = {};
};

struct DeleteRecord {
    EntryId id;
    int64_t time = 0;
};

struct RemoveRecord {
    EntryId id;
};

struct CountRecord {
    Context context;
    std::string key;
    std::string text;
    int64_t count = 0;
};

struct FixRecord {
    Context context;
    std::string key;
    std::string text;
    int64_t position = 0;
};

struct PhraseRecord {
    std::string code;
    std::string text;
    int64_t weight = 0;
    int64_t time = 0;
};

struct PhraseRemoveRecord {
    std::string code;
    std::string text;
    int64_t time = 0;
};

struct SourceRecord {
    std::string id;
    std::string name;
    std::string format;
    SourceStatus status = SourceStatus::On;
    int64_t created = 0;
};

struct SlotRecord {
    std::string scope;
    std::string key;
    std::string value;
};

struct OrderRecord {
    std::string scope;
    std::string key;
    std::string value;
};

struct RecentRecord {
    Context context;
    std::string key;
    std::string text;
};

struct PersonalRecord {
    std::string key;
    std::string text;
    int64_t count = 0;
};

struct MetaRecord {
    std::string name;
    std::string value;
};

using Record =
    std::variant<EntryRecord, DeleteRecord, RemoveRecord, CountRecord, FixRecord, PhraseRecord, PhraseRemoveRecord,
                 SourceRecord, SlotRecord, OrderRecord, RecentRecord, PersonalRecord, MetaRecord>;

} // namespace learning
} // namespace msime
