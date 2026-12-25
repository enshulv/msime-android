#include "msime/learning/user_data.h"

#include "learning/line_format.h"
#include "learning/user_journal.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cstdlib>
#include <map>
#include <mutex>
#include <set>

namespace msime {
namespace learning {

namespace {

constexpr const char *kWordsImported = "migrated-user-dictionary";
constexpr const char *kPhrasesImported = "migrated-quick-phrases";
constexpr const char *kImportedSuffix = ".migrated";

struct LegacyWords {
    std::vector<Record> records;
    bool has_bad_lines = false;
};

LegacyWords read_legacy_words(std::string_view content, const UserState &state) {
    LegacyWords legacy;
    std::map<std::pair<std::string, std::string>, int64_t> weights;
    std::vector<std::pair<std::string, std::string>> order;
    for (const std::string_view line : split_on(content, '\n')) {
        if (line.empty() || line.front() == '#') continue;
        const auto parts = split_on(line, '\t');
        const std::string key(parts[0]);
        const std::string text(parts.size() >= 2 ? parts[1] : std::string_view());
        if (text.empty() || !is_plain_text(key) || !is_plain_text(text)) {
            legacy.has_bad_lines = true;
            continue;
        }
        const int weight = parts.size() >= 3 ? std::max(1, std::atoi(std::string(parts[2]).c_str())) : 1;
        if (weights.insert_or_assign({key, text}, weight).second) order.emplace_back(key, text);
    }
    for (const auto &word : order) {
        const EntryId id{DictionaryKind::Pinyin, word.first, word.second};
        if (state.entry(id) || state.deleted(id)) continue;
        legacy.records.emplace_back(EntryRecord{id, weights[word], 0, Origin::Added, 0});
    }
    return legacy;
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
        records.emplace_back(PhraseRecord{std::string(line.substr(0, tab)), text, QuickPhrases::kDefaultWeight, 0});
    }
    return records;
}

} // namespace

std::shared_ptr<UserData> UserData::open(const std::string &directory) {
    static std::mutex mutex;
    static std::map<std::string, std::weak_ptr<UserData>> opened;
    if (directory.empty()) return std::shared_ptr<UserData>(new UserData(nullptr, system_files()));
    const std::lock_guard<std::mutex> lock(mutex);
    std::weak_ptr<UserData> &slot = opened[directory];
    std::shared_ptr<UserData> data = slot.lock();
    if (!data) {
        data = open(directory, system_files());
        slot = data;
    }
    return data;
}

std::shared_ptr<UserData> UserData::open(const std::string &directory, std::shared_ptr<Files> files) {
    auto journal = std::make_unique<UserJournal>(directory, files);
    return std::shared_ptr<UserData>(new UserData(std::move(journal), std::move(files)));
}

UserData::UserData(std::unique_ptr<UserJournal> journal, std::shared_ptr<Files> files)
    : files_(std::move(files)), journal_(std::move(journal)), words_(journal_.get()), phrases_(journal_.get()) {
    words_.reload();
    phrases_.reload();
}

UserData::~UserData() = default;

bool UserData::import_user_dictionary(const std::string &legacy_path) {
    const std::lock_guard<std::mutex> lock(imports_);
    if (!journal_ || journal_->store().read_only()) return false;
    std::string content;
    const ReadResult read = files_->read(legacy_path, content);
    if (read != ReadResult::Ok) return read == ReadResult::Missing;

    if (!journal_->state().meta(kWordsImported)) {
        LegacyWords legacy = read_legacy_words(content, journal_->state());
        if (legacy.has_bad_lines) journal_->store().quarantine("user_dict.tsv", content);
        legacy.records.emplace_back(MetaRecord{kWordsImported, "1"});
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

bool UserData::import_quick_phrases(std::string_view lines) {
    const std::lock_guard<std::mutex> lock(imports_);
    if (!journal_ || journal_->store().read_only()) return false;
    if (journal_->state().meta(kPhrasesImported)) return journal_->store().compact();
    std::vector<Record> records = read_legacy_phrases(lines, journal_->state());
    records.emplace_back(MetaRecord{kPhrasesImported, "1"});
    const bool stored = journal_->store().adopt(records);
    phrases_.reload();
    return stored;
}

} // namespace learning
} // namespace msime
