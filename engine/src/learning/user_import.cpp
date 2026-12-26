#include "msime/learning/user_import.h"

#include "learning/legacy_dictionary.h"
#include "learning/merge.h"
#include "msime/utf8.h"

namespace msime {
namespace learning {

namespace {

bool is_word_list(const std::string &path) {
    constexpr std::string_view suffix = ".tsv";
    return path.size() >= suffix.size() && path.compare(path.size() - suffix.size(), suffix.size(), suffix) == 0;
}

} // namespace

UserImport::UserImport(std::shared_ptr<UserData> data, LegacyCatalog catalog, std::shared_ptr<Files> files)
    : data_(std::move(data)), catalog_(std::move(catalog)), files_(std::move(files)) {}

void UserImport::grow_tables_once() {
    if (tables_grown_) return;
    size_t incoming = 0;
    for (const auto &file : staged_) incoming += file.second.size();
    data_->reserve_words(incoming);
    tables_grown_ = true;
}

int UserImport::stage(const std::string &path) {
    tables_grown_ = false;
    std::string content;
    if (files_->read(path, content) != ReadResult::Ok) return -1;
    if (is_word_list(path)) {
        LegacyWords words = read_legacy_words(content, UserState{}, catalog_, PinOrder::Count);
        staged_[path] = std::move(words.records);
        return static_cast<int>(words.unplaced);
    }
    auto records = read_snapshot(content);
    if (!records) return -1;
    staged_[path] = std::move(*records);
    return 0;
}

int UserImport::commit(const std::string &path) {
    const auto found = staged_.find(path);
    if (found == staged_.end()) return -1;
    grow_tables_once();
    return data_->merge_records(found->second);
}

bool UserImport::persist() {
    return data_->persist();
}

} // namespace learning
} // namespace msime
