#pragma once

#include "msime/learning/records.h"

#include <list>
#include <string>
#include <unordered_map>
#include <utility>
#include <vector>

namespace msime {
namespace learning {

template <class Value> class OrderedTable {
  public:
    using Items = std::list<std::pair<std::string, Value>>;

    OrderedTable() = default;
    OrderedTable(const OrderedTable &other) : items_(other.items_) { reindex(); }
    OrderedTable &operator=(const OrderedTable &other) {
        items_ = other.items_;
        reindex();
        return *this;
    }
    OrderedTable(OrderedTable &&) = default;
    OrderedTable &operator=(OrderedTable &&) = default;

    void put(const std::string &id, Value value) {
        auto found = index_.find(id);
        if (found != index_.end()) {
            found->second->second = std::move(value);
            return;
        }
        items_.emplace_back(id, std::move(value));
        index_.emplace(id, std::prev(items_.end()));
    }
    void erase(const std::string &id) {
        auto found = index_.find(id);
        if (found == index_.end()) return;
        items_.erase(found->second);
        index_.erase(found);
    }
    template <class Predicate> void erase_if(Predicate predicate) {
        for (auto it = items_.begin(); it != items_.end();) {
            if (predicate(it->second)) {
                index_.erase(it->first);
                it = items_.erase(it);
            } else {
                ++it;
            }
        }
    }
    const Value *find(const std::string &id) const {
        auto found = index_.find(id);
        return found == index_.end() ? nullptr : &found->second->second;
    }
    size_t size() const { return items_.size(); }
    void reserve_more(size_t count) { index_.reserve(items_.size() + count); }
    typename Items::const_iterator begin() const { return items_.begin(); }
    typename Items::const_iterator end() const { return items_.end(); }

  private:
    void reindex() {
        index_.clear();
        for (auto it = items_.begin(); it != items_.end(); ++it) index_.emplace(it->first, it);
    }

    Items items_;
    std::unordered_map<std::string, typename Items::iterator> index_;
};

class UserState {
  public:
    void apply(const Record &record);
    void reserve_entries(size_t count) { entries_.reserve_more(count); }
    void drop_entry(const EntryId &id);
    bool holds_counted_entries() const;
    std::vector<Record> records() const;
    // Applies to `into` every record of this state that merging `incoming` has to look at.
    void copy_related(const Record &incoming, UserState &into) const;

    const EntryRecord *entry(const EntryId &id) const;
    bool deleted(const EntryId &id) const;
    int64_t count(const Context &context, const std::string &key, const std::string &text) const;
    int64_t fixed_position(const Context &context, const std::string &key, const std::string &text) const;
    const std::string *meta(const std::string &name) const;
    std::vector<FixRecord> fixed(const Context &context) const;
    const RecentRecord *recent(const Context &context) const;
    const std::string *slot(const std::string &scope, const std::string &key) const;
    const std::string *order(const std::string &scope, const std::string &key) const;
    int64_t personal(const std::string &key, const std::string &text) const;
    int64_t personal_total(const std::string &text) const;
    const OrderedTable<PersonalRecord> &personals() const { return personals_; }

    const OrderedTable<EntryRecord> &entries() const { return entries_; }
    const OrderedTable<PhraseRecord> &phrases() const { return phrases_; }
    const OrderedTable<SourceRecord> &sources() const { return sources_; }

  private:
    struct Applier;

    OrderedTable<EntryRecord> entries_;
    OrderedTable<DeleteRecord> deletions_;
    OrderedTable<std::vector<CountRecord>> counts_;
    OrderedTable<std::vector<FixRecord>> fixes_;
    OrderedTable<PhraseRecord> phrases_;
    OrderedTable<PhraseRemoveRecord> removed_phrases_;
    OrderedTable<SourceRecord> sources_;
    OrderedTable<SlotRecord> slots_;
    OrderedTable<OrderRecord> orders_;
    OrderedTable<RecentRecord> recents_;
    OrderedTable<PersonalRecord> personals_;
    std::unordered_map<std::string, int64_t> personal_totals_;
    OrderedTable<MetaRecord> metas_;
};

} // namespace learning
} // namespace msime
