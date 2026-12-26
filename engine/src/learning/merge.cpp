#include "learning/merge.h"

#include "learning/line_format.h"
#include "learning/store_files.h"
#include "msime/learning/user_store.h"

#include <string>
#include <unordered_map>

namespace msime {
namespace learning {

namespace {

std::string joined(char table, std::initializer_list<std::string_view> parts) {
    std::string id(1, table);
    for (const std::string_view part : parts) {
        id += std::to_string(part.size());
        id.push_back(':');
        id += part;
    }
    return id;
}

std::string kind_text(DictionaryKind kind) {
    return std::to_string(static_cast<int>(kind));
}

std::string word_id(const EntryId &id) {
    return joined('e', {kind_text(id.kind), id.key, id.text});
}

std::string place_id(const FixRecord &fix) {
    return joined('p', {kind_text(fix.context.kind), fix.context.input, std::to_string(fix.position)});
}

struct Identity {
    std::string operator()(const EntryRecord &r) const { return word_id(r.id); }
    std::string operator()(const DeleteRecord &r) const { return word_id(r.id); }
    std::string operator()(const RemoveRecord &r) const { return word_id(r.id); }
    std::string operator()(const CountRecord &r) const {
        return joined('c', {kind_text(r.context.kind), r.context.input, r.key, r.text});
    }
    std::string operator()(const FixRecord &r) const {
        return joined('f', {kind_text(r.context.kind), r.context.input, r.key, r.text});
    }
    std::string operator()(const PhraseRecord &r) const { return joined('q', {r.code, r.text}); }
    std::string operator()(const PhraseRemoveRecord &r) const { return joined('q', {r.code, r.text}); }
    std::string operator()(const SourceRecord &r) const { return joined('s', {r.id}); }
    std::string operator()(const SlotRecord &r) const { return joined('l', {r.scope, r.key}); }
    std::string operator()(const OrderRecord &r) const { return joined('o', {r.scope, r.key}); }
    std::string operator()(const RecentRecord &r) const {
        return joined('r', {kind_text(r.context.kind), r.context.input});
    }
    std::string operator()(const PersonalRecord &r) const { return joined('n', {r.key, r.text}); }
    std::string operator()(const MetaRecord &r) const { return joined('m', {r.name}); }
};

int64_t time_of(const Record &record) {
    if (const auto *entry = std::get_if<EntryRecord>(&record)) return entry->time;
    if (const auto *deletion = std::get_if<DeleteRecord>(&record)) return deletion->time;
    if (const auto *phrase = std::get_if<PhraseRecord>(&record)) return phrase->time;
    if (const auto *removal = std::get_if<PhraseRemoveRecord>(&record)) return removal->time;
    return 0;
}

bool wins(const Record &theirs, const Record &ours) {
    const auto *their_word = std::get_if<EntryRecord>(&theirs);
    const auto *our_word = std::get_if<EntryRecord>(&ours);
    if (their_word && our_word &&
        (their_word->origin == Origin::Temporary) != (our_word->origin == Origin::Temporary)) {
        return our_word->origin == Origin::Temporary;
    }
    if (const auto *source = std::get_if<SourceRecord>(&theirs)) {
        const auto *local = std::get_if<SourceRecord>(&ours);
        return local && source->status == SourceStatus::Deleted && local->status != SourceStatus::Deleted;
    }
    return time_of(theirs) > time_of(ours);
}

} // namespace

std::optional<std::vector<Record>> read_snapshot(std::string_view content) {
    std::vector<std::string_view> lines = split_on(content, '\n');
    if (!lines.empty() && lines.back().empty()) lines.pop_back();
    if (lines.size() < 2) return std::nullopt;
    const auto head = verified(lines.front());
    const auto tail = verified(lines.back());
    if (!head || !tail) return std::nullopt;
    const auto head_fields = split_on(*head, '\t');
    if (head_fields.size() < 4 || head_fields[0] != "H" || head_fields[1] != store_file::kMagic ||
        head_fields[3] != "snapshot" || parse_number(head_fields[2]) != UserStore::kFormatVersion) {
        return std::nullopt;
    }
    const auto tail_fields = split_on(*tail, '\t');
    if (tail_fields.size() != 2 || tail_fields[0] != "E" ||
        parse_number(tail_fields[1]) != static_cast<int64_t>(lines.size() - 2)) {
        return std::nullopt;
    }
    std::vector<Record> records;
    for (size_t i = 1; i + 1 < lines.size(); ++i) {
        const auto body = verified(lines[i]);
        auto record = body ? decode_record(*body) : std::nullopt;
        if (!record) return std::nullopt;
        records.push_back(std::move(*record));
    }
    return records;
}

std::vector<Record> merged_changes(const UserState &local, const std::vector<Record> &backup) {
    std::unordered_map<std::string, Record> ours;
    std::unordered_map<std::string, bool> taken_places;
    for (const Record &record : local.records()) {
        if (const auto *fix = std::get_if<FixRecord>(&record)) taken_places.emplace(place_id(*fix), true);
        ours.emplace(std::visit(Identity{}, record), record);
    }
    std::vector<Record> changes;
    for (const Record &record : backup) {
        const auto found = ours.find(std::visit(Identity{}, record));
        if (found != ours.end()) {
            if (wins(record, found->second)) changes.push_back(record);
            continue;
        }
        if (const auto *fix = std::get_if<FixRecord>(&record)) {
            if (taken_places.count(place_id(*fix)) != 0 || local.deleted({fix->context.kind, fix->key, fix->text})) {
                continue;
            }
        }
        if (const auto *count = std::get_if<CountRecord>(&record)) {
            if (local.deleted({count->context.kind, count->key, count->text})) continue;
        }
        changes.push_back(record);
    }
    return changes;
}

} // namespace learning
} // namespace msime
