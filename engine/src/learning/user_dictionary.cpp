#include "msime/learning/user_dictionary.h"

#include "learning/user_journal.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>

namespace msime {

namespace {

char kind_mark(DictionaryKind kind) {
    return static_cast<char>('a' + static_cast<int>(kind));
}

std::string bucket_of(DictionaryKind kind, const std::string &key) {
    return kind_mark(kind) + key;
}

std::string id_of(DictionaryKind kind, const std::string &key, const std::string &value) {
    return bucket_of(kind, std::to_string(key.size()) + ':' + key + value);
}

std::string initials_of(const std::string &key) {
    std::string initials;
    for (const auto &segment : split_key(key)) {
        if (!segment.empty()) initials.push_back(segment[0]);
    }
    return initials;
}

std::unique_ptr<UserWord> word_of(const learning::EntryRecord &entry) {
    return std::make_unique<UserWord>(UserWord{entry.id.kind, entry.id.key, initials_of(entry.id.key), entry.id.text,
                                               entry.weight, entry.dictionary_weight, entry.origin, entry.time, false,
                                               entry.sentence});
}

std::unique_ptr<UserWord> word_of(const learning::DeleteRecord &deletion) {
    return std::make_unique<UserWord>(UserWord{deletion.id.kind, deletion.id.key, initials_of(deletion.id.key),
                                               deletion.id.text, 0, 0, learning::Origin::Added, deletion.time, true});
}

std::vector<const UserWord *> found_in(const std::map<std::string, std::vector<const UserWord *>> &buckets,
                                       const std::string &bucket) {
    const auto found = buckets.find(bucket);
    return found == buckets.end() ? std::vector<const UserWord *>{} : found->second;
}

void take(std::map<std::string, std::vector<const UserWord *>> &buckets, const std::string &bucket,
          const UserWord *word) {
    const auto found = buckets.find(bucket);
    if (found == buckets.end()) return;
    found->second.erase(std::remove(found->second.begin(), found->second.end(), word), found->second.end());
    if (found->second.empty()) buckets.erase(found);
}

const learning::EntryId *id_in(const learning::Record &record) {
    if (const auto *entry = std::get_if<learning::EntryRecord>(&record)) return &entry->id;
    if (const auto *deletion = std::get_if<learning::DeleteRecord>(&record)) return &deletion->id;
    if (const auto *removal = std::get_if<learning::RemoveRecord>(&record)) return &removal->id;
    return nullptr;
}

} // namespace

int64_t effective_weight(const UserWord &word, int32_t dictionary_weight) {
    const int64_t current = static_cast<int64_t>(dictionary_weight) * learning::kWeightUnit;
    if (word.origin == learning::Origin::Temporary && dictionary_weight > 0) return current;
    if (word.origin == learning::Origin::Learned && word.dictionary_weight != current) {
        return std::max(word.weight, current);
    }
    return word.weight;
}

DictionaryKind dictionary_kind_of(const Candidate &candidate) {
    return candidate.source == Source::English ? DictionaryKind::English : candidate.kind;
}

size_t adjusted_position(FrequencyMode mode, int step, size_t position) {
    switch (mode) {
    case FrequencyMode::Disabled: break;
    case FrequencyMode::Pin: return 1;
    case FrequencyMode::Halve: return (position - 1) / 2 + 1;
    case FrequencyMode::Linear: return position > static_cast<size_t>(step) ? position - static_cast<size_t>(step) : 1;
    case FrequencyMode::Promote: return position <= 5 ? std::max<size_t>(position, 2) - 1 : 5;
    }
    return position;
}

const learning::UserState &UserDictionary::state() const {
    return journal_ ? journal_->state() : local_;
}

void UserDictionary::reload() {
    words_.clear();
    by_key_.clear();
    by_jp_.clear();
    ++revision_;
    for (const learning::Record &record : state().records()) {
        if (const auto *entry = std::get_if<learning::EntryRecord>(&record)) {
            index(word_of(*entry));
        } else if (const auto *deletion = std::get_if<learning::DeleteRecord>(&record)) {
            index(word_of(*deletion));
        }
    }
}

bool UserDictionary::save() const {
    if (!journal_) return false;
    journal_->flush_soon();
    return true;
}

bool UserDictionary::holds_counted_entries() const {
    return state().holds_counted_entries();
}

bool UserDictionary::commit(const std::vector<learning::Record> &records) {
    if (records.empty()) return true;
    bool stored = false;
    if (journal_) {
        stored = journal_->commit(records);
    } else {
        for (const learning::Record &record : records) local_.apply(record);
    }
    for (const learning::Record &record : records) {
        if (const learning::EntryId *id = id_in(record)) refresh(*id);
    }
    ++revision_;
    return stored;
}

void UserDictionary::hold() {
    if (journal_) journal_->hold();
}

void UserDictionary::release() {
    if (journal_) journal_->release();
}

std::vector<learning::PersonalRecord> UserDictionary::personal_records() const {
    std::vector<learning::PersonalRecord> out;
    out.reserve(state().personals().size());
    for (const auto &item : state().personals()) out.push_back(item.second);
    return out;
}

void UserDictionary::expire(int64_t now) {
    if (!oldest_temporary_ || now - oldest_temporary_ <= kTemporaryLifetime) return;
    std::vector<learning::Record> expired;
    oldest_temporary_ = 0;
    for (const auto &item : words_) {
        const UserWord &word = *item.second;
        if (word.origin != learning::Origin::Temporary) continue;
        if (now - word.time > kTemporaryLifetime) {
            expired.emplace_back(learning::RemoveRecord{{word.kind, word.key, word.value}});
        } else if (!oldest_temporary_ || word.time < oldest_temporary_) {
            oldest_temporary_ = word.time;
        }
    }
    commit(expired);
}

void UserDictionary::index(std::unique_ptr<UserWord> word) {
    if (word->origin == learning::Origin::Temporary && (!oldest_temporary_ || word->time < oldest_temporary_)) {
        oldest_temporary_ = word->time;
    }
    by_key_[bucket_of(word->kind, word->key)].push_back(word.get());
    if (!word->jp.empty()) by_jp_[bucket_of(word->kind, word->jp)].push_back(word.get());
    words_[id_of(word->kind, word->key, word->value)] = std::move(word);
}

void UserDictionary::refresh(const learning::EntryId &id) {
    const auto found = words_.find(id_of(id.kind, id.key, id.text));
    if (found != words_.end()) {
        const UserWord *old = found->second.get();
        take(by_key_, bucket_of(old->kind, old->key), old);
        take(by_jp_, bucket_of(old->kind, old->jp), old);
        words_.erase(found);
    }
    if (const learning::EntryRecord *entry = state().entry(id)) {
        index(word_of(*entry));
    } else if (state().deleted(id)) {
        index(word_of(learning::DeleteRecord{id, 0}));
    }
}

const std::vector<const UserWord *> &UserDictionary::listed() const {
    if (listed_revision_ == revision_) return listed_;
    listed_.clear();
    for (const auto &item : state().entries()) {
        const learning::EntryRecord &entry = item.second;
        if (entry.origin != learning::Origin::Added && entry.origin != learning::Origin::Edited) continue;
        const UserWord *word = find(entry.id.kind, entry.id.key, entry.id.text);
        if (word) listed_.push_back(word);
    }
    listed_revision_ = revision_;
    return listed_;
}

const UserWord *UserDictionary::find(DictionaryKind kind, const std::string &key, const std::string &value) const {
    const auto found = words_.find(id_of(kind, key, value));
    return found == words_.end() ? nullptr : found->second.get();
}

int64_t UserDictionary::effective(DictionaryKind kind, const std::string &key, const std::string &value,
                                  int32_t dictionary_weight) const {
    const UserWord *word = find(kind, key, value);
    if (!word || word->deleted) return static_cast<int64_t>(dictionary_weight) * learning::kWeightUnit;
    return effective_weight(*word, dictionary_weight);
}

bool UserDictionary::deleted(DictionaryKind kind, const std::string &key, const std::string &value) const {
    const UserWord *word = find(kind, key, value);
    return word && word->deleted;
}

std::vector<const UserWord *> UserDictionary::at_key(DictionaryKind kind, const std::string &key) const {
    return found_in(by_key_, bucket_of(kind, key));
}

std::vector<const UserWord *> UserDictionary::at_jp(DictionaryKind kind, const std::string &jp) const {
    return found_in(by_jp_, bucket_of(kind, jp));
}

std::vector<const UserWord *> UserDictionary::with_prefix(DictionaryKind kind, const std::string &prefix) const {
    const std::string wanted = bucket_of(kind, prefix);
    std::vector<const UserWord *> out;
    for (auto it = by_key_.lower_bound(wanted); it != by_key_.end() && starts_with(it->first, wanted); ++it) {
        out.insert(out.end(), it->second.begin(), it->second.end());
    }
    return out;
}

std::vector<const UserWord *> UserDictionary::lookup_prefix(const std::string &prefix, size_t limit) const {
    std::vector<const UserWord *> out = with_prefix(DictionaryKind::Pinyin, prefix);
    if (out.size() > limit) out.resize(limit);
    return out;
}

int64_t UserDictionary::count(const learning::Context &context, const std::string &key,
                              const std::string &value) const {
    return state().count(context, key, value);
}

int64_t UserDictionary::fixed_position(const learning::Context &context, const std::string &key,
                                       const std::string &value) const {
    return state().fixed_position(context, key, value);
}

std::vector<learning::FixRecord> UserDictionary::fixed(const learning::Context &context) const {
    return state().fixed(context);
}

const learning::RecentRecord *UserDictionary::recent(const learning::Context &context) const {
    return state().recent(context);
}

const std::string *UserDictionary::slot(const std::string &scope, const std::string &key) const {
    return state().slot(scope, key);
}

const std::string *UserDictionary::order(const std::string &scope, const std::string &key) const {
    return state().order(scope, key);
}

} // namespace msime
