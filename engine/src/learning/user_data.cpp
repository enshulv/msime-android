#include "msime/learning/user_data.h"

#include "learning/legacy_dictionary.h"
#include "learning/line_format.h"
#include "learning/merge.h"
#include "learning/store_files.h"
#include "learning/user_journal.h"
#include "msime/utf8.h"

#include <algorithm>
#include <condition_variable>
#include <cstdlib>
#include <map>
#include <mutex>
#include <set>
#include <stdexcept>
#include <thread>

namespace msime {
namespace learning {

namespace {

constexpr const char *kWordsImported = "migrated-user-dictionary";
constexpr const char *kPhrasesImported = "migrated-quick-phrases";
constexpr const char *kImportedSuffix = ".migrated";
constexpr const char *kRowsRecovered = "recovered-user-dictionary-rows";
constexpr const char *kUnimportedLines = "unimported-user-dictionary-lines";
constexpr const char *kLegacyFile = "user_dict.tsv";

std::string words_marker(std::string_view name) {
    if (name == kLegacyFile) return kWordsImported;
    return std::string(kWordsImported) + '/' + std::string(name);
}

std::vector<Record> read_legacy_phrases(std::string_view lines, const UserState &state) {
    std::set<std::string> known;
    for (const auto &item : state.phrases()) known.insert(item.second.text);
    std::vector<Record> records;
    for (const std::string_view line : split_on(lines, '\n')) {
        const size_t tab = line.find('\t');
        if (tab == std::string_view::npos) continue;
        const std::string text(line.substr(tab + 1));
        if (text.empty() || !known.insert(text).second) continue;
        records.emplace_back(PhraseRecord{to_lower_ascii(line.substr(0, tab)), text, QuickPhrases::kDefaultWeight, 0});
    }
    return records;
}

struct Occupant {
    std::weak_ptr<UserData> data;
    std::thread::id owner;
    std::thread::id worker;
};

struct Occupancy {
    std::mutex mutex;
    std::condition_variable changed;
    std::map<std::string, Occupant> directories;

    void vacate(const std::string &directory) {
        const std::lock_guard<std::mutex> lock(mutex);
        directories.erase(directory);
        changed.notify_all();
    }
};

Occupancy &occupancy() {
    static Occupancy *const instance = new Occupancy;
    return *instance;
}

UserStore::Upgrade upgrade_with(const LegacyCatalog &catalog) {
    return
        [&catalog](UserState &state, const OlderWords &older) { return upgrade_counted_words(state, older, catalog); };
}

} // namespace

std::shared_ptr<UserData> UserData::open(const std::string &directory, const LegacyCatalog &catalog) {
    return open_shared(directory, system_files(), catalog);
}

std::shared_ptr<UserData> UserData::open_shared(const std::string &directory, std::shared_ptr<Files> files,
                                                const LegacyCatalog &catalog) {
    if (directory.empty()) return std::shared_ptr<UserData>(new UserData("", nullptr, std::move(files)));
    Occupancy &occupied = occupancy();
    const std::thread::id self = std::this_thread::get_id();
    {
        std::unique_lock<std::mutex> lock(occupied.mutex);
        for (auto found = occupied.directories.find(directory); found != occupied.directories.end();
             found = occupied.directories.find(directory)) {
            const Occupant &occupant = found->second;
            if (std::shared_ptr<UserData> data = occupant.data.lock()) return data;
            if (self == occupant.owner || self == occupant.worker) {
                throw std::logic_error("user data reopened by the thread that is opening or closing it");
            }
            occupied.changed.wait(lock);
        }
        occupied.directories[directory].owner = self;
    }
    auto close = [directory](UserData *closing) {
        Occupancy &table = occupancy();
        const std::thread::id worker = closing->journal_->worker_id();
        {
            const std::lock_guard<std::mutex> lock(table.mutex);
            Occupant &occupant = table.directories[directory];
            occupant.owner = std::this_thread::get_id();
            occupant.worker = worker;
            table.changed.notify_all();
        }
        delete closing;
        table.vacate(directory);
    };
    std::unique_ptr<UserData, decltype(close)> loaded(nullptr, close);
    try {
        auto journal = std::make_unique<UserJournal>(directory, files, upgrade_with(catalog));
        loaded.reset(new UserData(directory, std::move(journal), std::move(files)));
    } catch (...) {
        occupied.vacate(directory);
        throw;
    }
    const std::shared_ptr<UserData> data = std::move(loaded);
    {
        const std::lock_guard<std::mutex> lock(occupied.mutex);
        Occupant &occupant = occupied.directories[directory];
        occupant.data = data;
        occupant.owner = {};
        occupied.changed.notify_all();
    }
    return data;
}

std::shared_ptr<UserData> UserData::open(const std::string &directory, std::shared_ptr<Files> files,
                                         const LegacyCatalog &catalog) {
    auto journal = std::make_unique<UserJournal>(directory, files, upgrade_with(catalog));
    return std::shared_ptr<UserData>(new UserData(directory, std::move(journal), std::move(files)));
}

UserData::UserData(const std::string &directory, std::unique_ptr<UserJournal> journal, std::shared_ptr<Files> files)
    : directory_(directory), files_(std::move(files)), journal_(std::move(journal)), words_(journal_.get()),
      phrases_(journal_.get()) {
    words_.reload();
    phrases_.reload();
    load_in_background(true);
}

UserData::~UserData() = default;

bool UserData::import_user_dictionary(const std::string &legacy_path, const LegacyCatalog &catalog) {
    const std::lock_guard<std::mutex> lock(imports_);
    if (!journal_ || !writable_as_a_whole() || !complete(catalog)) return false;
    if (!recover_left_out_words(catalog)) return false;
    std::string content;
    const ReadResult read = files_->read(legacy_path, content);
    if (read != ReadResult::Ok) return read == ReadResult::Missing;

    const size_t slash = legacy_path.find_last_of('/');
    const std::string name = slash == std::string::npos ? legacy_path : legacy_path.substr(slash + 1);
    const std::string marker = words_marker(name);
    if (!journal_->state().meta(marker)) {
        LegacyWords legacy = read_legacy_words(content, journal_->state(), catalog);
        if (legacy.unimported_lines) {
            journal_->store().quarantine(name, content);
            if (name == kLegacyFile) {
                legacy.records.emplace_back(MetaRecord{kUnimportedLines, std::to_string(legacy.unimported_lines)});
            }
        }
        if (name == kLegacyFile) legacy.records.emplace_back(MetaRecord{kRowsRecovered, "1"});
        legacy.records.emplace_back(MetaRecord{marker, "1"});
        const bool stored = journal_->store().adopt(legacy.records);
        words_.reload();
        if (!stored) return false;
    } else if (!journal_->store().compact()) {
        return false;
    }

    const std::string kept = legacy_path + kImportedSuffix;
    std::string existing;
    if (files_->read(kept, existing) != ReadResult::Missing) return true;
    return files_->rename(legacy_path, kept);
}

bool UserData::recover_left_out_words(const LegacyCatalog &catalog) {
    std::vector<Record> records;
    if (!journal_->state().meta(kRowsRecovered)) {
        const std::string folder = directory_ + '/' + store_file::kQuarantine;
        bool found = false;
        for (const std::string &name : files_->list(folder)) {
            if (!starts_with(name, kLegacyFile)) continue;
            std::string content;
            if (files_->read(folder + '/' + name, content) != ReadResult::Ok) return false;
            found = true;
            for (Record &record : recover_legacy_words(content, journal_->state(), catalog)) {
                records.push_back(std::move(record));
            }
        }
        if (found) records.emplace_back(MetaRecord{kRowsRecovered, "1"});
    }
    if (records.empty()) records = recover_legacy_words({}, journal_->state(), catalog);
    if (records.empty()) return true;
    const bool stored = journal_->store().adopt(records);
    words_.reload();
    return stored;
}

int UserData::unimported_legacy_lines() const {
    const std::string *lines = journal_ ? journal_->state().meta(kUnimportedLines) : nullptr;
    return lines ? std::atoi(lines->c_str()) : 0;
}

bool UserData::import_quick_phrases(std::string_view lines) {
    const std::lock_guard<std::mutex> lock(imports_);
    if (!journal_ || !writable_as_a_whole()) return false;
    if (journal_->state().meta(kPhrasesImported)) return journal_->store().compact();
    std::vector<Record> records = read_legacy_phrases(lines, journal_->state());
    records.emplace_back(MetaRecord{kPhrasesImported, "1"});
    const bool stored = journal_->store().adopt(records);
    phrases_.reload();
    return stored;
}

bool UserData::readable() const {
    return !journal_ || !journal_->store().read_only();
}

bool UserData::writable_as_a_whole() const {
    return !journal_->store().read_only() && !journal_->store().report().upgrade_pending;
}

bool UserData::export_snapshot(const std::string &path) {
    if (!journal_ || !writable_as_a_whole()) return false;
    const size_t slash = path.find_last_of('/');
    const std::string beside = slash == std::string::npos ? std::string() : path.substr(0, slash + 1);
    const std::string seeds = beside + store_file::kSeeds;
    for (const auto &item : journal_->state().sources()) {
        if (item.second.status == SourceStatus::Deleted) continue;
        const std::string name = '/' + item.second.id + store_file::kSeedSuffix;
        std::string words;
        const ReadResult read = files_->read(directory_ + '/' + store_file::kSeeds + name, words);
        if (read == ReadResult::Missing) continue;
        if (read != ReadResult::Ok) return false;
        files_->make_directory(seeds);
        if (!files_->write(seeds + name, words)) return false;
    }
    const std::string partial = path + ".part";
    const std::string state = journal_->store().encode_state();
    return !state.empty() && files_->write(partial, state) && files_->sync(partial) && files_->rename(partial, path);
}

int UserData::merge_snapshot(const std::string &path, const std::string &seeds_directory) {
    std::string content;
    if (!journal_ || !writable_as_a_whole() || files_->read(path, content) != ReadResult::Ok) return -1;
    const auto backup = read_snapshot(content);
    if (!backup) return -1;
    std::vector<Record> changes = merged_changes(journal_->state(), *backup);
    const std::string seeds = directory_ + '/' + store_file::kSeeds;
    std::vector<std::string> fileless;
    for (const Record &record : changes) {
        const auto *source = std::get_if<SourceRecord>(&record);
        if (!source || source->status == SourceStatus::Deleted) continue;
        if (source->id.find_first_of("/\\") != std::string::npos || starts_with(source->id, ".")) return -1;
        const std::string name = source->id + store_file::kSeedSuffix;
        std::string words;
        const ReadResult read = files_->read(seeds_directory + '/' + name, words);
        if (read == ReadResult::Missing) {
            fileless.push_back(source->id);
            continue;
        }
        if (read != ReadResult::Ok) return -1;
        if (!write_seed_file(source->id, words)) return -1;
    }
    changes.erase(std::remove_if(changes.begin(), changes.end(),
                                 [&](const Record &record) {
                                     const auto *source = std::get_if<SourceRecord>(&record);
                                     return source && std::count(fileless.begin(), fileless.end(), source->id) != 0;
                                 }),
                  changes.end());
    const bool stored = journal_->commit(changes, UnsavedChange::Discard);
    words_.reload();
    phrases_.reload();
    stock_seeds();
    journal_->flush_soon();
    return stored ? static_cast<int>(changes.size()) : -1;
}

void UserData::reserve_words(size_t count) {
    const std::lock_guard<std::mutex> lock(imports_);
    if (!journal_) return;
    journal_->store().reserve_entries(count);
    words_.reserve(count);
}

int UserData::merge_records(const std::vector<Record> &records) {
    const std::lock_guard<std::mutex> lock(imports_);
    if (!journal_ || journal_->store().read_only()) return -1;
    UserState related;
    for (const Record &record : records) journal_->state().copy_related(record, related);
    std::vector<Record> changes = merged_changes(related, records);
    int built_in = 0;
    for (const Record &record : records) {
        const auto *incoming = std::get_if<EntryRecord>(&record);
        if (!incoming || incoming->time != 0) continue;
        const EntryRecord *local = related.entry(incoming->id);
        if (!local || local->origin != Origin::Learned) continue;
        if (incoming->origin == Origin::Added) ++built_in;
        if (incoming->origin != Origin::Edited) continue;
        EntryRecord listed = *local;
        listed.origin = Origin::Edited;
        changes.emplace_back(std::move(listed));
    }
    const bool stored = words_.commit(changes);
    for (const Record &record : changes) {
        if (std::holds_alternative<PhraseRecord>(record) || std::holds_alternative<PhraseRemoveRecord>(record)) {
            phrases_.reload();
            break;
        }
    }
    journal_->flush_soon();
    return stored ? built_in : -1;
}

bool UserData::persist() {
    return journal_ && journal_->store().persist();
}

bool UserData::clear() {
    if (!journal_) return false;
    const bool cleared = journal_->store().clear();
    words_.reload();
    phrases_.reload();
    stock_seeds();
    return cleared;
}

} // namespace learning
} // namespace msime
