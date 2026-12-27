#pragma once

#include "msime/learning/files.h"
#include "msime/learning/quick_phrases.h"
#include "msime/learning/user_dictionary.h"

#include <cstdint>
#include <functional>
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

class UserData {
  public:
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

  private:
    bool writable_as_a_whole() const;
    bool recover_left_out_words(const LegacyCatalog &catalog);

    UserData(const std::string &directory, std::unique_ptr<UserJournal> journal, std::shared_ptr<Files> files);

    std::string directory_;
    std::shared_ptr<Files> files_;
    std::unique_ptr<UserJournal> journal_;
    UserDictionary words_;
    QuickPhrases phrases_;
    std::mutex imports_;
};

} // namespace learning
} // namespace msime
