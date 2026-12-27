#include "msime/learning/user_state.h"

#include <algorithm>
#include <initializer_list>

namespace msime {
namespace learning {

namespace {

std::string table_id(std::initializer_list<std::string_view> parts) {
    std::string id;
    for (const std::string_view part : parts) {
        id += std::to_string(part.size());
        id.push_back(':');
        id += part;
    }
    return id;
}

std::string kind_id(DictionaryKind kind) {
    return std::to_string(static_cast<int>(kind));
}

std::string id_of(const EntryId &id) {
    return table_id({kind_id(id.kind), id.key, id.text});
}

bool same_context(const Context &a, const Context &b) {
    return a.kind == b.kind && a.input == b.input;
}

template <class Value> const Value *in_context(const std::vector<Value> *values, const Context &context) {
    if (!values) return nullptr;
    for (const Value &value : *values) {
        if (same_context(value.context, context)) return &value;
    }
    return nullptr;
}

template <class Value> void set_in_context(OrderedTable<std::vector<Value>> &table, const Value &record, bool keep) {
    const std::string id = table_id({kind_id(record.context.kind), record.key, record.text});
    std::vector<Value> values;
    if (const auto *found = table.find(id)) values = *found;
    const auto same = [&](const Value &value) { return same_context(value.context, record.context); };
    values.erase(std::remove_if(values.begin(), values.end(), same), values.end());
    if (keep) values.push_back(record);
    if (values.empty()) {
        table.erase(id);
    } else {
        table.put(id, std::move(values));
    }
}

} // namespace

struct UserState::Applier {
    UserState &state;

    void forget_usage(const EntryId &id) const {
        state.counts_.erase(id_of(id));
        state.fixes_.erase(id_of(id));
        if (id.kind == DictionaryKind::Pinyin) set_personal({id.key, id.text, 0});
    }

    void set_personal(const PersonalRecord &r) const {
        const std::string id = table_id({r.key, r.text});
        const PersonalRecord *old = state.personals_.find(id);
        const int64_t change = std::max<int64_t>(r.count, 0) - (old ? old->count : 0);
        if (change != 0 && (state.personal_totals_[r.text] += change) == 0) state.personal_totals_.erase(r.text);
        if (r.count > 0) {
            state.personals_.put(id, r);
        } else {
            state.personals_.erase(id);
        }
    }

    void operator()(const EntryRecord &r) const {
        state.deletions_.erase(id_of(r.id));
        state.entries_.put(id_of(r.id), r);
    }
    void operator()(const DeleteRecord &r) const {
        state.entries_.erase(id_of(r.id));
        forget_usage(r.id);
        state.deletions_.put(id_of(r.id), r);
    }
    void operator()(const RemoveRecord &r) const {
        state.entries_.erase(id_of(r.id));
        forget_usage(r.id);
        state.deletions_.erase(id_of(r.id));
    }
    void operator()(const CountRecord &r) const { set_in_context(state.counts_, r, r.count != 0); }
    void operator()(const FixRecord &r) const {
        if (r.position != 0) vacate(r);
        set_in_context(state.fixes_, r, r.position != 0);
    }
    void vacate(const FixRecord &taken) const {
        std::vector<FixRecord> displaced;
        for (const auto &item : state.fixes_) {
            for (const FixRecord &fix : item.second) {
                if (same_context(fix.context, taken.context) && fix.position == taken.position)
                    displaced.push_back(fix);
            }
        }
        for (const FixRecord &fix : displaced) set_in_context(state.fixes_, fix, false);
    }
    void operator()(const PhraseRecord &r) const {
        state.removed_phrases_.erase(table_id({r.code, r.text}));
        state.phrases_.put(table_id({r.code, r.text}), r);
    }
    void operator()(const PhraseRemoveRecord &r) const {
        state.phrases_.erase(table_id({r.code, r.text}));
        state.removed_phrases_.put(table_id({r.code, r.text}), r);
    }
    void operator()(const SourceRecord &r) const { state.sources_.put(r.id, r); }
    void operator()(const SlotRecord &r) const { state.slots_.put(table_id({r.scope, r.key}), r); }
    void operator()(const OrderRecord &r) const { state.orders_.put(table_id({r.scope, r.key}), r); }
    void operator()(const RecentRecord &r) const {
        state.recents_.put(table_id({kind_id(r.context.kind), r.context.input}), r);
    }
    void operator()(const PersonalRecord &r) const { set_personal(r); }
    void operator()(const MetaRecord &r) const { state.metas_.put(r.name, r); }
};

int64_t UserState::personal(const std::string &key, const std::string &text) const {
    const PersonalRecord *found = personals_.find(table_id({key, text}));
    return found ? found->count : 0;
}

int64_t UserState::personal_total(const std::string &text) const {
    const auto found = personal_totals_.find(text);
    return found == personal_totals_.end() ? 0 : found->second;
}

void UserState::apply(const Record &record) {
    std::visit(Applier{*this}, record);
}

void UserState::drop_entry(const EntryId &id) {
    entries_.erase(id_of(id));
}

bool UserState::holds_counted_entries() const {
    return std::any_of(entries_.begin(), entries_.end(), [](const auto &item) { return item.second.counted; });
}

std::vector<Record> UserState::records() const {
    std::vector<Record> records;
    const auto each = [&](const auto &table) {
        for (const auto &item : table) records.emplace_back(item.second);
    };
    const auto each_context = [&](const auto &table) {
        for (const auto &item : table) {
            for (const auto &record : item.second) records.emplace_back(record);
        }
    };
    each(deletions_);
    each(entries_);
    each_context(counts_);
    each_context(fixes_);
    each(removed_phrases_);
    each(phrases_);
    each(sources_);
    each(slots_);
    each(orders_);
    each(recents_);
    each(personals_);
    each(metas_);
    return records;
}

void UserState::copy_related(const Record &incoming, UserState &into) const {
    const auto word = [&](const EntryId &id) {
        if (const EntryRecord *entry = this->entry(id)) into.apply(*entry);
        if (const DeleteRecord *deletion = deletions_.find(id_of(id))) into.apply(*deletion);
    };
    if (const auto *entry = std::get_if<EntryRecord>(&incoming)) word(entry->id);
    if (const auto *deletion = std::get_if<DeleteRecord>(&incoming)) word(deletion->id);
    if (const auto *removal = std::get_if<RemoveRecord>(&incoming)) word(removal->id);
    if (const auto *fix = std::get_if<FixRecord>(&incoming)) {
        word({fix->context.kind, fix->key, fix->text});
        for (const FixRecord &local : fixed(fix->context)) into.apply(local);
    }
    const auto phrase = [&](const std::string &id) {
        if (const PhraseRecord *kept = phrases_.find(id)) into.apply(*kept);
        if (const PhraseRemoveRecord *removed = removed_phrases_.find(id)) into.apply(*removed);
    };
    if (const auto *added = std::get_if<PhraseRecord>(&incoming)) phrase(table_id({added->code, added->text}));
    if (const auto *gone = std::get_if<PhraseRemoveRecord>(&incoming)) phrase(table_id({gone->code, gone->text}));
}

const EntryRecord *UserState::entry(const EntryId &id) const {
    return entries_.find(id_of(id));
}

bool UserState::deleted(const EntryId &id) const {
    return deletions_.find(id_of(id)) != nullptr;
}

std::vector<EntryId> UserState::used_ids() const {
    std::vector<EntryId> ids;
    for (const auto &item : entries_) ids.push_back(item.second.id);
    for (const auto &item : counts_) {
        for (const CountRecord &record : item.second) ids.push_back({record.context.kind, record.key, record.text});
    }
    for (const auto &item : fixes_) {
        for (const FixRecord &record : item.second) ids.push_back({record.context.kind, record.key, record.text});
    }
    return ids;
}

int64_t UserState::count(const Context &context, const std::string &key, const std::string &text) const {
    const CountRecord *found = in_context(counts_.find(table_id({kind_id(context.kind), key, text})), context);
    return found ? found->count : 0;
}

int64_t UserState::fixed_position(const Context &context, const std::string &key, const std::string &text) const {
    const FixRecord *found = in_context(fixes_.find(table_id({kind_id(context.kind), key, text})), context);
    return found ? found->position : 0;
}

std::vector<FixRecord> UserState::fixed(const Context &context) const {
    std::vector<FixRecord> out;
    for (const auto &item : fixes_) {
        if (const FixRecord *found = in_context(&item.second, context)) out.push_back(*found);
    }
    return out;
}

const RecentRecord *UserState::recent(const Context &context) const {
    return recents_.find(table_id({kind_id(context.kind), context.input}));
}

const std::string *UserState::slot(const std::string &scope, const std::string &key) const {
    const SlotRecord *found = slots_.find(table_id({scope, key}));
    return found ? &found->value : nullptr;
}

const std::string *UserState::order(const std::string &scope, const std::string &key) const {
    const OrderRecord *found = orders_.find(table_id({scope, key}));
    return found ? &found->value : nullptr;
}

const std::string *UserState::meta(const std::string &name) const {
    const MetaRecord *found = metas_.find(name);
    return found ? &found->value : nullptr;
}

} // namespace learning
} // namespace msime
