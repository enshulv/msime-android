#pragma once

#include "msime/learning/files.h"
#include "msime/learning/quick_phrases.h"
#include "msime/learning/seeds.h"
#include "msime/learning/user_dictionary.h"

#include <cstdint>
#include <functional>
#include <future>
#include <memory>
#include <mutex>
#include <optional>
#include <string>
#include <string_view>
#include <utility>
#include <vector>

namespace msime {
namespace learning {

// What the importer of the pre-journal file needs from the dictionaries, in dictionary weight units.
struct LegacyCatalog {
    std::function<std::optional<int64_t>(DictionaryKind, const std::string &key, const std::string &text)> weight;
    std::function<int64_t(DictionaryKind, const std::string &key)> top;
    std::function<std::vector<std::pair<std::string, int64_t>>(const std::string &text)> pinyin_readings;
    std::function<int64_t()> now;
    std::function<bool()> tables_complete;
    std::function<bool(DictionaryKind, const std::string &key, const std::string &text)> listed_under_longer_key;
};

struct SeedSource {
    std::string id;
    std::string name;
    std::string format;
    bool on = false;
    int64_t created = 0;
};

class UserData {
  public:
    static constexpr size_t kLongestSourceName = 80;
    static constexpr size_t kMostSeedWords = 500000;

    static std::shared_ptr<UserData> open(const std::string &directory, const LegacyCatalog &catalog);
    static std::shared_ptr<UserData> open(const std::string &directory, std::shared_ptr<Files> files,
                                          const LegacyCatalog &catalog);
    static std::shared_ptr<UserData> open_shared(const std::string &directory, std::shared_ptr<Files> files,
                                                 const LegacyCatalog &catalog);

    ~UserData();
    UserData(const UserData &) = delete;
    UserData &operator=(const UserData &) = delete;

    UserDictionary &words() { return words_; }
    QuickPhrases &phrases() { return phrases_; }

    bool import_user_dictionary(const std::string &legacy_path, const LegacyCatalog &catalog);
    int unimported_legacy_lines() const;
    bool import_quick_phrases(std::string_view lines);

    bool export_snapshot(const std::string &path);
    int merge_snapshot(const std::string &path, const std::string &seeds_directory);
    bool clear();
    // Adds records that are newer than or unknown to the local ones, at a cost that grows with the records alone.
    // An added word the dictionaries already know keeps its place; it is listed when the record says it was edited by
    // hand, and counted otherwise. Returns that count, or -1 when nothing could be written.
    int merge_records(const std::vector<Record> &records);
    void reserve_words(size_t count);
    // True once everything committed so far would survive a power cut.
    bool persist();

    bool readable() const;

    std::vector<SeedSource> seed_sources() const;
    std::shared_ptr<const SeedBlock> seed_block(const std::string &id);
    bool can_store_seeds() const;
    std::string new_seed_id(int64_t now);
    bool write_seed_file(const std::string &id, const std::string &content) const;
    void drop_seed_file(const std::string &id) const;
    bool add_seed_source(const std::string &id, const std::string &name, const std::string &format,
                         std::shared_ptr<const SeedBlock> block, int64_t now);
    bool switch_seed_source(const std::string &id, bool on);
    bool rename_seed_source(const std::string &id, const std::string &name);
    bool delete_seed_source(
        const std::string &id,
        const std::function<bool(DictionaryKind, const std::string &key, const std::string &text)> &shipped);
    void load_seed_blocks();
    void release_switched_off();
    std::shared_ptr<const SeedBlock> read_seed_block(const std::string &id) const;
    bool pack_due(const std::string &format) const;
    bool retire_pack_source(
        const std::string &id,
        const std::function<bool(DictionaryKind, const std::string &key, const std::string &text)> &shipped);

  private:
    bool writable_as_a_whole() const;
    bool recover_left_out_words(const LegacyCatalog &catalog);

    UserData(const std::string &directory, std::unique_ptr<UserJournal> journal, std::shared_ptr<Files> files);

    void stock_seeds();
    void load_in_background(bool switched_on_only);
    bool
    drop_source(const SourceRecord &changed,
                const std::function<bool(DictionaryKind, const std::string &key, const std::string &text)> &shipped);
    const SourceRecord *live_source(const std::string &id) const;
    void release_in_background(std::vector<std::shared_ptr<const SeedBlock>> blocks);
    std::string seed_path(const std::string &id) const;
    std::string seed_index_path(const std::string &id) const;
    bool write_whole(const std::string &path, const std::string &content) const;
    void rewrite_seed_index(const std::string &id) const;

    std::string directory_;
    std::shared_ptr<Files> files_;
    std::unique_ptr<UserJournal> journal_;
    UserDictionary words_;
    QuickPhrases phrases_;
    std::mutex imports_;
    int64_t issued_seed_ids_ = 0;
    std::future<void> releasing_;
};

} // namespace learning
} // namespace msime
