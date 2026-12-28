#pragma once

#include "msime/learning/records.h"
#include "msime/learning/seeds.h"
#include "msime/learning/user_state.h"
#include "msime/types/candidate.h"
#include "msime/types/input.h"
#include "msime/types/learning_permit.h"

#include <cstddef>
#include <cstdint>
#include <functional>
#include <future>
#include <map>
#include <memory>
#include <optional>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <vector>

namespace msime {

namespace learning {
class UserJournal;
}

struct UserWord {
    DictionaryKind kind = DictionaryKind::Pinyin;
    std::string key;
    std::string jp;
    std::string value;
    int64_t weight = 0;
    int64_t dictionary_weight = 0;
    learning::Origin origin = learning::Origin::Added;
    int64_t time = 0;
    bool deleted = false;
    SentenceWeight sentence = {};

    bool learned() const { return learning::traits_of(origin).learned; }
    bool added() const { return learning::traits_of(origin).added; }
    bool temporary() const { return learning::traits_of(origin).temporary; }
    bool offered_alone() const { return !learned() || sentence.pinned(); }
};

int64_t effective_weight(const UserWord &word, int32_t dictionary_weight);

DictionaryKind dictionary_kind_of(const Candidate &candidate);

size_t adjusted_position(FrequencyMode mode, int step, size_t position);

// The user data every query reads. All changes go through commit().
class UserDictionary {
  public:
    static constexpr int32_t kAddedWeight = 10;
    static constexpr int64_t kTemporaryLifetime = int64_t{30} * 86400;

    explicit UserDictionary(learning::UserJournal *journal = nullptr) : journal_(journal) {}

    void reload();
    bool holds_counted_entries() const;
    bool save() const;
    void reserve(size_t count) { words_.reserve(words_.size() + count); }
    bool commit(const std::vector<learning::Record> &records,
                learning::UnsavedChange if_unsaved = learning::UnsavedChange::KeepForLater);
    class [[nodiscard]] Holding {
      public:
        explicit Holding(UserDictionary &words) : words_(words) { words_.hold(); }
        ~Holding() { words_.release(); }
        Holding(const Holding &) = delete;
        Holding &operator=(const Holding &) = delete;

      private:
        UserDictionary &words_;
    };
    void expire(int64_t now);
    uint64_t revision() const { return revision_; }

    const learning::SeedShelf &seeds() const { return seeds_; }
    void restock(const std::function<void(learning::SeedShelf &)> &change);
    using ArrivingSeeds = std::vector<std::pair<std::string, std::shared_ptr<const learning::SeedBlock>>>;
    using ArrivingMarks = std::vector<std::pair<std::string, learning::SeedMarks>>;
    void expect_seeds(std::future<ArrivingSeeds> arriving, ArrivingMarks marks);
    void admit_seeds();
    void await_seeds();
    bool seeds_arriving() const { return arriving_seeds_.valid(); }
    void keep_switched_off(bool keep) { keeps_switched_off_ = keep; }
    bool keeps_switched_off() const { return keeps_switched_off_; }
    void remember_unless_seeded(const LearningPermit &permit, const learning::EntryRecord &record);
    bool holds_seed(DictionaryKind kind, const std::string &key, const std::string &value) const;
    bool has_seed_sources() const;
    bool owns(DictionaryKind kind, const std::string &key, const std::string &value) const;
    std::vector<learning::EntryId> used_ids() const;

    const UserWord *find(DictionaryKind kind, const std::string &key, const std::string &value) const;
    const UserWord *live(DictionaryKind kind, const std::string &key, const std::string &value) const;
    int64_t effective(DictionaryKind kind, const std::string &key, const std::string &value,
                      int32_t dictionary_weight) const;
    bool deleted(DictionaryKind kind, const std::string &key, const std::string &value) const;
    std::vector<const UserWord *> at_key(DictionaryKind kind, const std::string &key) const;
    std::vector<const UserWord *> at_jp(DictionaryKind kind, const std::string &jp) const;
    std::vector<const UserWord *> with_prefix(DictionaryKind kind, const std::string &prefix) const;
    std::vector<const UserWord *> records_at_key(DictionaryKind kind, const std::string &key) const;
    std::vector<const UserWord *> records_at_jp(DictionaryKind kind, const std::string &jp) const;
    std::vector<const UserWord *> records_with_prefix(DictionaryKind kind, const std::string &prefix) const;

    int64_t count(const learning::Context &context, const std::string &key, const std::string &value) const;
    int64_t fixed_position(const learning::Context &context, const std::string &key, const std::string &value) const;
    std::vector<learning::FixRecord> fixed(const learning::Context &context) const;
    const learning::RecentRecord *recent(const learning::Context &context) const;
    const std::string *slot(const std::string &scope, const std::string &key) const;
    const std::string *order(const std::string &scope, const std::string &key) const;

    // How often a word was picked by hand, summed over its readings.
    bool has_personal_counts() const { return state().personals().size() != 0; }
    int64_t personal_count(const std::string &text) const { return state().personal_total(text); }
    int64_t personal_count(const std::string &key, const std::string &text) const {
        return state().personal(key, text);
    }
    size_t personal_size() const { return state().personals().size(); }
    std::vector<learning::PersonalRecord> personal_records() const;

    // Words the user added or edited, oldest first.
    size_t size() const { return listed().size(); }
    bool empty() const { return listed().empty(); }
    const UserWord &at(size_t index) const { return *listed()[index]; }

    // Pinyin records at an exact key or initials.
    std::vector<const UserWord *> lookup(const std::string &key) const { return at_key(DictionaryKind::Pinyin, key); }
    std::vector<const UserWord *> lookup_jp(const std::string &jp) const { return at_jp(DictionaryKind::Pinyin, jp); }

  private:
    void hold();
    void release();

    using Buckets = std::map<std::string, std::vector<const UserWord *>>;

    const learning::UserState &state() const;
    void refresh(const learning::EntryId &id);
    void index(std::unique_ptr<UserWord> word);
    void count_deletion(const UserWord &word);
    void forget_deletion(const UserWord &word);
    const std::vector<const UserWord *> &listed() const;

    learning::UserJournal *journal_;
    learning::UserState local_;
    learning::SeedShelf seeds_;
    std::future<ArrivingSeeds> arriving_seeds_;
    ArrivingMarks arriving_marks_;
    bool keeps_switched_off_ = false;
    std::unordered_map<std::string, std::unique_ptr<UserWord>> words_;
    Buckets by_key_;
    Buckets by_jp_;
    int64_t oldest_temporary_ = 0;
    std::unordered_multiset<std::string> deletions_;
    uint64_t revision_ = 1;
    mutable std::vector<const UserWord *> listed_;
    mutable uint64_t listed_revision_ = 0;
};

} // namespace msime
